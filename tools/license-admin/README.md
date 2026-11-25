# Nexo Contable — Herramienta de Administración de Licencias (PC / Escritorio)

Herramienta independiente para Windows, macOS o Linux diseñada para emitir, firmar, controlar y entregar por WhatsApp licencias mensuales offline para **Nexo Contable**.

## Arquitectura de Seguridad Offline

1. **Separación de claves (ECDSA P-256 / SHA256withECDSA)**:
   - La **clave privada** (`keys/private_key.pem`) vive **únicamente en tu computadora**. Nunca se incluye en el APK de Android.
   - La **clave pública** (`keys/public_key.spki.b64`) se incrusta en la app Android en `LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64`.
2. **Códigos únicos e irrepetibles**:
   - Cada código emitido lleva un `licenseId` único y se vincula criptográficamente al `installationId` (`NX-...`) del teléfono del cliente (o `*` para lotes genéricos).
   - La app registra localmente cada código consumido en `consumed_license_tokens` para impedir su reutilización en esa instalación.
3. **Limitaciones honestas sin servidor**:
   - Sin conexión ni servidor central, una app 100% offline no puede detectar si un código comodín (`*`) se reutilizó en dos teléfonos totalmente aislados, ni impedir manipulaciones extremas del reloj del sistema operativo. Por eso se recomienda emitir códigos vinculados al `installationId` específico de cada comercio.

## Requisitos

- Python 3.10+
- `openssl` en el `PATH` (incluido en Linux/macOS y en Git for Windows). Opcionalmente `pip install cryptography` para acelerar la firma de lotes grandes de 5,000 códigos.

## Uso Rápido

### 1. Inicializar claves (una sola vez)
```bash
python3 nexo_license_admin.py init-keys
```
Copia el valor `SPKI Base64` generado en `app/src/main/java/com/example/core/LicenseVerifier.kt` (`DEFAULT_PUBLIC_KEY_SPKI_BASE64`) antes de compilar tu APK de distribución.

### 2. Emitir licencia mensual individual (vinculada al dispositivo)
```bash
python3 nexo_license_admin.py issue \
  --business "Bodega La Estrella" \
  --device-id "NX-8F3A21C0" \
  --months 1
```
Esto guarda el registro en `admin_licenses.db` como `EMITIDO` e imprime el mensaje listo para copiar y enviar por WhatsApp (calculando meses calendario exactos, opcional `--days`).

### 3. Emitir código de migración (cambio de teléfono)
```bash
python3 nexo_license_admin.py issue \
  --business "Bodega La Estrella" \
  --device-id "NX-NUEVO991" \
  --months 1 \
  --migration
```

### 4. Generar un lote de hasta 5,000 códigos únicos
```bash
python3 nexo_license_admin.py batch --count 5000 --prefix "Tienda" --out-csv lote_5000.csv
```

### 5. Actualizar estados y consultar inventario de licencias
```bash
python3 nexo_license_admin.py mark --license-id NX-20260401-ABCD-0001 --status ACTIVADO
python3 nexo_license_admin.py list --status ACTIVADO
python3 nexo_license_admin.py export-whatsapp --license-id NX-20260401-ABCD-0001
```
Estados soportados: `EMITIDO`, `ACTIVADO`, `VENCIDO`, `CANCELADO`.

### 6. Consola visual local en el navegador
```bash
python3 nexo_license_admin.py web --port 8765
```
Abre `http://127.0.0.1:8765` en tu navegador (solo escucha en localhost, sin Internet).
