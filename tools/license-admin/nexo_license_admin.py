#!/usr/bin/env python3
"""
Nexo Contable — Herramienta de Administración de Licencias Offline (Escritorio)

Genera pares de claves ECDSA P-256 (secp256r1), emite códigos únicos de un solo uso
(hasta 5,000 por lote) vinculados al ID de instalación del teléfono o códigos de migración,
gestiona estados (EMITIDO, ACTIVADO, VENCIDO, CANCELADO) en SQLite local y prepara
mensajes listos para enviar por WhatsApp.

IMPORTANTE: La clave privada NUNCA debe incluirse en el APK de Android.
Solo la clave pública SPKI Base64 se coloca en LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64.
"""

from __future__ import annotations

import argparse
import base64
import csv
import html
import http.server
import json
import os
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import urllib.parse
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Any

TOKEN_PREFIX = "NEXO1"
VALID_STATES = ("EMITIDO", "ACTIVADO", "VENCIDO", "CANCELADO")
MAX_BATCH_SIZE = 5000

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_DB_PATH = BASE_DIR / "admin_licenses.db"
DEFAULT_KEYS_DIR = BASE_DIR / "keys"


def b64url_encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def b64url_decode(text: str) -> bytes:
    pad = "=" * ((4 - len(text) % 4) % 4)
    return base64.urlsafe_b64decode(text + pad)


def _find_openssl() -> str:
    exe = shutil.which("openssl")
    if not exe:
        raise RuntimeError(
            "No se encontró 'openssl' en el PATH del sistema. "
            "Instala OpenSSL o Git for Windows para usar la firma ECDSA P-256."
        )
    return exe


def ensure_keypair(keys_dir: Path = DEFAULT_KEYS_DIR, force: bool = False) -> tuple[Path, Path, str]:
    """Generates or loads an ECDSA P-256 (prime256v1 / secp256r1) keypair."""
    keys_dir.mkdir(parents=True, exist_ok=True)
    priv_path = keys_dir / "private_key.pem"
    pub_pem_path = keys_dir / "public_key.pem"
    pub_b64_path = keys_dir / "public_key.spki.b64"

    if force or not priv_path.exists() or not pub_pem_path.exists():
        openssl = _find_openssl()
        subprocess.run(
            [openssl, "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(priv_path)],
            check=True,
            capture_output=True,
        )
        subprocess.run(
            [openssl, "ec", "-in", str(priv_path), "-pubout", "-out", str(pub_pem_path)],
            check=True,
            capture_output=True,
        )

    der_proc = subprocess.run(
        [_find_openssl(), "ec", "-pubin", "-in", str(pub_pem_path), "-outform", "DER"],
        check=True,
        capture_output=True,
    )
    spki_b64 = base64.b64encode(der_proc.stdout).decode("ascii")
    pub_b64_path.write_text(spki_b64 + "\n", encoding="utf-8")
    return priv_path, pub_pem_path, spki_b64


def sign_payload_bytes(payload_bytes: bytes, priv_key_path: Path) -> bytes:
    """Signs raw payload bytes using SHA256withECDSA (DER encoded ASN.1 signature)."""
    openssl = _find_openssl()
    with tempfile.NamedTemporaryFile(delete=False) as tf:
        tf.write(payload_bytes)
        tmp_path = tf.name
    try:
        proc = subprocess.run(
            [openssl, "dgst", "-sha256", "-sign", str(priv_key_path), tmp_path],
            check=True,
            capture_output=True,
        )
        return proc.stdout
    finally:
        try:
            os.remove(tmp_path)
        except OSError:
            pass


def verify_token_signature(token: str, pub_pem_path: Path) -> dict[str, Any]:
    """Verifies a NEXO1 token against the PEM public key and returns the decoded payload."""
    parts = token.strip().split(".")
    if len(parts) != 3 or parts[0] != TOKEN_PREFIX:
        raise ValueError("Formato de token inválido.")
    payload_bytes = b64url_decode(parts[1])
    sig_bytes = b64url_decode(parts[2])

    openssl = _find_openssl()
    with tempfile.NamedTemporaryFile(delete=False) as pf, tempfile.NamedTemporaryFile(delete=False) as sf:
        pf.write(payload_bytes)
        sf.write(sig_bytes)
        p_path, s_path = pf.name, sf.name
    try:
        proc = subprocess.run(
            [openssl, "dgst", "-sha256", "-verify", str(pub_pem_path), "-signature", s_path, p_path],
            capture_output=True,
        )
        if proc.returncode != 0:
            raise ValueError("Firma digital ECDSA inválida.")
    finally:
        for fp in (p_path, s_path):
            try:
                os.remove(fp)
            except OSError:
                pass

    return json.loads(payload_bytes.decode("utf-8"))


@dataclass
class LicenseRecord:
    license_id: str
    business_name: str
    device_id: str
    plan: str
    is_migration: bool
    issued_at_ms: int
    expires_at_ms: int
    status: str
    token: str
    notes: str = ""


class LicenseAdminStore:
    def __init__(self, db_path: Path = DEFAULT_DB_PATH) -> None:
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS licenses (
                    license_id TEXT PRIMARY KEY,
                    business_name TEXT NOT NULL,
                    device_id TEXT NOT NULL,
                    plan TEXT NOT NULL,
                    is_migration INTEGER NOT NULL DEFAULT 0,
                    issued_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    status TEXT NOT NULL DEFAULT 'EMITIDO',
                    token TEXT NOT NULL,
                    notes TEXT NOT NULL DEFAULT '',
                    updated_at_ms INTEGER NOT NULL
                )
                """
            )
            conn.execute("CREATE INDEX IF NOT EXISTS idx_licenses_status ON licenses(status)")
            conn.execute("CREATE INDEX IF NOT EXISTS idx_licenses_device ON licenses(device_id)")

    def insert_many(self, records: list[LicenseRecord]) -> None:
        now = int(time.time() * 1000)
        with self._connect() as conn:
            conn.executemany(
                """
                INSERT INTO licenses (
                    license_id, business_name, device_id, plan, is_migration,
                    issued_at_ms, expires_at_ms, status, token, notes, updated_at_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                [
                    (
                        r.license_id,
                        r.business_name,
                        r.device_id,
                        r.plan,
                        1 if r.is_migration else 0,
                        r.issued_at_ms,
                        r.expires_at_ms,
                        r.status,
                        r.token,
                        r.notes,
                        now,
                    )
                    for r in records
                ],
            )

    def update_status(self, license_id: str, new_status: str, notes: str | None = None) -> bool:
        if new_status not in VALID_STATES:
            raise ValueError(f"Estado inválido. Usa: {', '.join(VALID_STATES)}")
        now = int(time.time() * 1000)
        with self._connect() as conn:
            if notes is not None:
                cur = conn.execute(
                    "UPDATE licenses SET status = ?, notes = ?, updated_at_ms = ? WHERE license_id = ?",
                    (new_status, notes, now, license_id),
                )
            else:
                cur = conn.execute(
                    "UPDATE licenses SET status = ?, updated_at_ms = ? WHERE license_id = ?",
                    (new_status, now, license_id),
                )
            return cur.rowcount > 0

    def list_records(self, status_filter: str | None = None, limit: int = 200) -> list[sqlite3.Row]:
        with self._connect() as conn:
            if status_filter and status_filter in VALID_STATES:
                return conn.execute(
                    "SELECT * FROM licenses WHERE status = ? ORDER BY issued_at_ms DESC, license_id DESC LIMIT ?",
                    (status_filter, limit),
                ).fetchall()
            return conn.execute(
                "SELECT * FROM licenses ORDER BY issued_at_ms DESC, license_id DESC LIMIT ?",
                (limit,),
            ).fetchall()

    def get_record(self, license_id: str) -> sqlite3.Row | None:
        with self._connect() as conn:
            return conn.execute("SELECT * FROM licenses WHERE license_id = ?", (license_id,)).fetchone()

    def stats(self) -> dict[str, int]:
        with self._connect() as conn:
            rows = conn.execute("SELECT status, COUNT(*) as cnt FROM licenses GROUP BY status").fetchall()
            out = {s: 0 for s in VALID_STATES}
            for row in rows:
                out[row["status"]] = int(row["cnt"])
            out["TOTAL"] = sum(out.values())
            return out


def build_signed_token(
    priv_key_path: Path,
    license_id: str,
    business_name: str,
    device_id: str,
    plan: str = "MONTHLY",
    days: int = 30,
    is_migration: bool = False,
    issued_at_ms: int | None = None,
) -> tuple[str, int, int]:
    now_ms = issued_at_ms if issued_at_ms is not None else int(time.time() * 1000)
    expires_ms = now_ms + int(days) * 86_400_000
    payload_obj = {
        "v": 1,
        "licenseId": license_id,
        "business": business_name.strip(),
        "deviceId": device_id.strip(),
        "plan": plan,
        "migration": bool(is_migration),
        "issuedAt": now_ms,
        "expiresAt": expires_ms,
    }
    payload_bytes = json.dumps(payload_obj, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    sig_bytes = sign_payload_bytes(payload_bytes, priv_key_path)
    token = f"{TOKEN_PREFIX}.{b64url_encode(payload_bytes)}.{b64url_encode(sig_bytes)}"
    return token, now_ms, expires_ms


def format_whatsapp_message(
    license_id: str,
    business_name: str,
    device_id: str,
    expires_at_ms: int,
    token: str,
    is_migration: bool = False,
) -> str:
    exp_str = time.strftime("%d/%m/%Y", time.localtime(expires_at_ms / 1000))
    tipo = "Código de Migración / Cambio de Equipo" if is_migration else "Código de Licencia Mensual"
    return (
        f"*Nexo Contable — {tipo}*\n"
        f"Negocio: {business_name or 'Cliente'}\n"
        f"ID Licencia: {license_id}\n"
        f"Instalación autorizada: {device_id}\n"
        f"Válido hasta: {exp_str}\n\n"
        f"Copia y pega este código completo en Gestión > Licencia:\n\n"
        f"{token}\n\n"
        f"_Código único e intransferible. No requiere Internet para activarse._"
    )


def issue_batch_fast_compatible(
    store: LicenseAdminStore,
    priv_key_path: Path,
    count: int,
    business_prefix: str = "Lote Comercial",
    device_id: str = "*",
    plan: str = "MONTHLY",
    days: int = 30,
    is_migration: bool = False,
    notes: str = "",
) -> list[LicenseRecord]:
    if count < 1 or count > MAX_BATCH_SIZE:
        raise ValueError(f"La cantidad por lote debe estar entre 1 y {MAX_BATCH_SIZE}.")
    date_tag = time.strftime("%Y%m%d")
    batch_uid = uuid.uuid4().hex[:4].upper()
    base_ms = int(time.time() * 1000)

    records: list[LicenseRecord] = []
    # Use `cryptography` if available for ultra-fast 5,000-code signing; fallback to openssl CLI.
    try:
        from cryptography.hazmat.primitives import hashes, serialization
        from cryptography.hazmat.primitives.asymmetric import ec

        priv_obj = serialization.load_pem_private_key(priv_key_path.read_bytes(), password=None)
        use_crypto_lib = True
    except Exception:
        priv_obj = None
        use_crypto_lib = False

    for i in range(1, count + 1):
        lic_id = f"NX-{date_tag}-{batch_uid}-{i:04d}"
        biz = f"{business_prefix} #{i:04d}".strip()
        exp_ms = base_ms + days * 86_400_000
        if use_crypto_lib and priv_obj is not None:
            payload_obj = {
                "v": 1,
                "licenseId": lic_id,
                "business": biz,
                "deviceId": device_id.strip(),
                "plan": plan,
                "migration": bool(is_migration),
                "issuedAt": base_ms,
                "expiresAt": exp_ms,
            }
            payload_bytes = json.dumps(payload_obj, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
            sig_bytes = priv_obj.sign(payload_bytes, ec.ECDSA(hashes.SHA256()))
            token = f"{TOKEN_PREFIX}.{b64url_encode(payload_bytes)}.{b64url_encode(sig_bytes)}"
        else:
            token, _, exp_ms = build_signed_token(
                priv_key_path=priv_key_path,
                license_id=lic_id,
                business_name=biz,
                device_id=device_id,
                plan=plan,
                days=days,
                is_migration=is_migration,
                issued_at_ms=base_ms,
            )
        records.append(
            LicenseRecord(
                license_id=lic_id,
                business_name=biz,
                device_id=device_id.strip(),
                plan=plan,
                is_migration=is_migration,
                issued_at_ms=base_ms,
                expires_at_ms=exp_ms,
                status="EMITIDO",
                token=token,
                notes=notes,
            )
        )
    store.insert_many(records)
    return records


def run_web_server(store: LicenseAdminStore, keys_dir: Path, port: int = 8765) -> None:
    priv_path, _, spki_b64 = ensure_keypair(keys_dir)

    class Handler(http.server.BaseHTTPRequestHandler):
        def _send_html(self, body: str, status: int = 200) -> None:
            raw = body.encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def do_GET(self) -> None:
            parsed = urllib.parse.urlparse(self.path)
            qs = urllib.parse.parse_qs(parsed.query)
            status_filter = qs.get("status", [""])[0]
            msg = qs.get("msg", [""])[0]
            stats = store.stats()
            rows = store.list_records(status_filter=status_filter or None, limit=150)

            rows_html = []
            for r in rows:
                exp_str = time.strftime("%d/%m/%Y", time.localtime(r["expires_at_ms"] / 1000))
                wa_text = format_whatsapp_message(
                    r["license_id"], r["business_name"], r["device_id"], r["expires_at_ms"], r["token"], bool(r["is_migration"])
                )
                rows_html.append(
                    f"<tr>"
                    f"<td><code>{html.escape(r['license_id'])}</code></td>"
                    f"<td>{html.escape(r['business_name'])}</td>"
                    f"<td><code>{html.escape(r['device_id'])}</code></td>"
                    f"<td>{exp_str}</td>"
                    f"<td><strong>{html.escape(r['status'])}</strong></td>"
                    f"<td><textarea readonly rows='2' style='width:240px;font-size:11px'>{html.escape(wa_text)}</textarea></td>"
                    f"<td>"
                    f"<form method='post' action='/mark' style='display:inline'>"
                    f"<input type='hidden' name='license_id' value='{html.escape(r['license_id'])}'/>"
                    f"<select name='status'>"
                    + "".join(
                        f"<option value='{s}' {'selected' if r['status'] == s else ''}>{s}</option>"
                        for s in VALID_STATES
                    )
                    + "</select> <button type='submit'>Guardar</button></form>"
                    f"</td>"
                    f"</tr>"
                )

            page = f"""<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8"/>
<title>Nexo Contable — Admin de Licencias</title>
<style>
  body {{ font-family: system-ui, sans-serif; margin: 24px; background: #f4f7fb; color: #0f172a; }}
  .card {{ background: #fff; border: 1px solid #dbe2ec; border-radius: 10px; padding: 16px; margin-bottom: 16px; }}
  h1, h2 {{ color: #0d253f; margin-top: 0; }}
  table {{ width: 100%; border-collapse: collapse; font-size: 13px; }}
  th, td {{ border-bottom: 1px solid #e2e8f0; padding: 8px; text-align: left; vertical-align: top; }}
  th {{ background: #0d253f; color: #fff; }}
  input, select, button {{ padding: 6px 10px; margin: 4px 2px; }}
  button {{ background: #1e5bb8; color: #fff; border: none; border-radius: 6px; cursor: pointer; }}
  .stats {{ display: flex; gap: 16px; flex-wrap: wrap; }}
  .stat {{ background: #e8eef7; padding: 8px 14px; border-radius: 8px; font-weight: 600; }}
  .notice {{ background: #dcfce7; border: 1px solid #86efac; padding: 10px; border-radius: 8px; margin-bottom: 12px; }}
</style>
</head>
<body>
<h1>Nexo Contable — Consola de Licencias Offline</h1>
{"<div class='notice'>" + html.escape(msg) + "</div>" if msg else ""}
<div class="card">
  <h2>Clave Pública SPKI (para LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64 en Android)</h2>
  <textarea readonly rows="2" style="width:100%;font-family:monospace">{html.escape(spki_b64)}</textarea>
  <p style="font-size:12px;color:#475569">La clave privada permanece exclusivamente en <code>{html.escape(str(priv_path))}</code>.</p>
</div>
<div class="card">
  <h2>Resumen</h2>
  <div class="stats">
    <div class="stat">Total: {stats['TOTAL']}</div>
    <div class="stat">EMITIDO: {stats['EMITIDO']}</div>
    <div class="stat">ACTIVADO: {stats['ACTIVADO']}</div>
    <div class="stat">VENCIDO: {stats['VENCIDO']}</div>
    <div class="stat">CANCELADO: {stats['CANCELADO']}</div>
  </div>
</div>
<div class="card">
  <h2>Emitir Licencia Individual o Lote (hasta 5,000)</h2>
  <form method="post" action="/issue">
    <input name="business" placeholder="Nombre del negocio" required />
    <input name="device_id" placeholder="ID instalación (ej. NX-XXXX o *)" required />
    <input name="days" type="number" value="30" min="1" max="3650" style="width:80px" /> días
    <input name="count" type="number" value="1" min="1" max="5000" style="width:80px" /> códigos
    <label><input type="checkbox" name="migration" value="1" /> Migración</label>
    <button type="submit">Generar y Firmar</button>
  </form>
</div>
<div class="card">
  <h2>Licencias Registradas (últimas 150)</h2>
  <p>Filtrar:
    <a href="/">Todas</a> |
    <a href="/?status=EMITIDO">EMITIDO</a> |
    <a href="/?status=ACTIVADO">ACTIVADO</a> |
    <a href="/?status=VENCIDO">VENCIDO</a> |
    <a href="/?status=CANCELADO">CANCELADO</a>
  </p>
  <table>
    <thead><tr><th>ID</th><th>Negocio</th><th>Dispositivo</th><th>Vence</th><th>Estado</th><th>Mensaje WhatsApp</th><th>Acción</th></tr></thead>
    <tbody>{"".join(rows_html)}</tbody>
  </table>
</div>
</body>
</html>"""
            self._send_html(page)

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length).decode("utf-8")
            form = urllib.parse.parse_qs(raw)
            if self.path == "/issue":
                biz = form.get("business", ["Cliente"])[0]
                dev = form.get("device_id", ["*"])[0]
                days = int(form.get("days", ["30"])[0])
                count = int(form.get("count", ["1"])[0])
                mig = "migration" in form
                records = issue_batch_fast_compatible(
                    store=store,
                    priv_key_path=priv_path,
                    count=count,
                    business_prefix=biz,
                    device_id=dev,
                    days=days,
                    is_migration=mig,
                )
                msg = f"Generados {len(records)} código(s) correctamente."
            elif self.path == "/mark":
                lic_id = form.get("license_id", [""])[0]
                st = form.get("status", ["EMITIDO"])[0]
                store.update_status(lic_id, st)
                msg = f"Estado de {lic_id} actualizado a {st}."
            else:
                msg = "Acción no reconocida."
            self.send_response(303)
            self.send_header("Location", "/?msg=" + urllib.parse.quote(msg))
            self.end_headers()

    print(f"Consola web local de Nexo Licencias disponible en http://127.0.0.1:{port}")
    http.server.ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Nexo Contable — Admin de Licencias Offline")
    parser.add_argument("--db", type=Path, default=DEFAULT_DB_PATH, help="Ruta SQLite de licencias")
    parser.add_argument("--keys-dir", type=Path, default=DEFAULT_KEYS_DIR, help="Directorio de claves ECDSA")

    sub = parser.add_subparsers(dest="cmd", required=True)

    p_init = sub.add_parser("init-keys", help="Genera o muestra el par de claves ECDSA P-256")
    p_init.add_argument("--force", action="store_true", help="Sobrescribe claves existentes")

    p_issue = sub.add_parser("issue", help="Emite un código de licencia único")
    p_issue.add_argument("--business", required=True, help="Nombre del negocio")
    p_issue.add_argument("--device-id", required=True, help="ID de instalación (NX-...) o *")
    p_issue.add_argument("--days", type=int, default=30, help="Vigencia en días (default 30)")
    p_issue.add_argument("--plan", default="MONTHLY", help="Nombre del plan")
    p_issue.add_argument("--migration", action="store_true", help="Marcar como código de migración")
    p_issue.add_argument("--notes", default="", help="Notas internas")

    p_batch = sub.add_parser("batch", help="Genera hasta 5,000 códigos únicos en lote")
    p_batch.add_argument("--count", type=int, required=True, help="Cantidad (1..5000)")
    p_batch.add_argument("--prefix", default="Comercio", help="Prefijo de negocio")
    p_batch.add_argument("--device-id", default="*", help="ID de dispositivo o *")
    p_batch.add_argument("--days", type=int, default=30, help="Vigencia en días")
    p_batch.add_argument("--out-csv", type=Path, default=None, help="Exportar lote a archivo CSV")

    p_mark = sub.add_parser("mark", help="Actualiza el estado de una licencia")
    p_mark.add_argument("--license-id", required=True)
    p_mark.add_argument("--status", required=True, choices=VALID_STATES)
    p_mark.add_argument("--notes", default=None)

    p_list = sub.add_parser("list", help="Lista licencias registradas")
    p_list.add_argument("--status", choices=VALID_STATES, default=None)
    p_list.add_argument("--limit", type=int, default=50)

    p_wa = sub.add_parser("export-whatsapp", help="Imprime el mensaje WhatsApp de una licencia")
    p_wa.add_argument("--license-id", required=True)

    p_web = sub.add_parser("web", help="Inicia consola visual local en el navegador")
    p_web.add_argument("--port", type=int, default=8765)

    args = parser.parse_args(argv)
    store = LicenseAdminStore(args.db)

    if args.cmd == "init-keys":
        priv_path, pub_path, spki_b64 = ensure_keypair(args.keys_dir, force=args.force)
        print(f"Clave privada (SOLO PC): {priv_path}")
        print(f"Clave pública PEM:       {pub_path}")
        print(f"SPKI Base64 para Android (LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64):\n{spki_b64}")
        return 0

    if args.cmd == "issue":
        priv_path, _, _ = ensure_keypair(args.keys_dir)
        records = issue_batch_fast_compatible(
            store=store,
            priv_key_path=priv_path,
            count=1,
            business_prefix=args.business,
            device_id=args.device_id,
            plan=args.plan,
            days=args.days,
            is_migration=args.migration,
            notes=args.notes,
        )
        rec = records[0]
        print(format_whatsapp_message(rec.license_id, args.business, rec.device_id, rec.expires_at_ms, rec.token, rec.is_migration))
        return 0

    if args.cmd == "batch":
        priv_path, _, _ = ensure_keypair(args.keys_dir)
        records = issue_batch_fast_compatible(
            store=store,
            priv_key_path=priv_path,
            count=args.count,
            business_prefix=args.prefix,
            device_id=args.device_id,
            days=args.days,
        )
        if args.out_csv:
            args.out_csv.parent.mkdir(parents=True, exist_ok=True)
            with args.out_csv.open("w", newline="", encoding="utf-8") as f:
                writer = csv.writer(f)
                writer.writerow(["license_id", "business", "device_id", "status", "expires_at_ms", "token"])
                for r in records:
                    writer.writerow([r.license_id, r.business_name, r.device_id, r.status, r.expires_at_ms, r.token])
            print(f"Exportados {len(records)} códigos a {args.out_csv}")
        else:
            print(f"Generados {len(records)} códigos únicos en {args.db}. Ejemplo primero: {records[0].license_id}")
        return 0

    if args.cmd == "mark":
        ok = store.update_status(args.license_id, args.status, args.notes)
        if not ok:
            print(f"No se encontró la licencia {args.license_id}", file=sys.stderr)
            return 1
        print(f"{args.license_id} -> {args.status}")
        return 0

    if args.cmd == "list":
        rows = store.list_records(status_filter=args.status, limit=args.limit)
        for r in rows:
            print(f"{r['license_id']} | {r['status']} | {r['device_id']} | {r['business_name']}")
        return 0

    if args.cmd == "export-whatsapp":
        r = store.get_record(args.license_id)
        if r is None:
            print(f"No existe {args.license_id}", file=sys.stderr)
            return 1
        print(
            format_whatsapp_message(
                r["license_id"], r["business_name"], r["device_id"], r["expires_at_ms"], r["token"], bool(r["is_migration"])
            )
        )
        return 0

    if args.cmd == "web":
        run_web_server(store, args.keys_dir, port=args.port)
        return 0

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
