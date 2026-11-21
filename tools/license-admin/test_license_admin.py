import tempfile
import unittest
from pathlib import Path

from nexo_license_admin import (
    LicenseAdminStore,
    ensure_keypair,
    format_whatsapp_message,
    issue_batch_fast_compatible,
    verify_token_signature,
)


class LicenseAdminToolTests(unittest.TestCase):
    def test_keypair_and_single_token_verify(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            priv_path, pub_path, spki_b64 = ensure_keypair(tmp_path / "keys")
            self.assertTrue(priv_path.exists())
            self.assertTrue(pub_path.exists())
            self.assertGreater(len(spki_b64), 40)

            store = LicenseAdminStore(tmp_path / "admin.db")
            records = issue_batch_fast_compatible(
                store=store,
                priv_key_path=priv_path,
                count=1,
                business_prefix="Cafetería Sol",
                device_id="NX-DEV1234",
                days=30,
                is_migration=True,
            )
            self.assertEqual(len(records), 1)
            rec = records[0]
            payload = verify_token_signature(rec.token, pub_path)
            self.assertEqual(payload["licenseId"], rec.license_id)
            self.assertEqual(payload["deviceId"], "NX-DEV1234")
            self.assertTrue(payload["migration"])

            msg = format_whatsapp_message(
                rec.license_id, rec.business_name, rec.device_id, rec.expires_at_ms, rec.token, rec.is_migration
            )
            self.assertIn(rec.token, msg)
            self.assertIn("NX-DEV1234", msg)

    def test_batch_5000_unique_codes_and_states(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            priv_path, _, _ = ensure_keypair(tmp_path / "keys")
            store = LicenseAdminStore(tmp_path / "admin.db")

            records = issue_batch_fast_compatible(
                store=store,
                priv_key_path=priv_path,
                count=5000,
                business_prefix="Comercio",
                device_id="*",
                days=30,
            )
            self.assertEqual(len(records), 5000)
            unique_ids = {r.license_id for r in records}
            unique_tokens = {r.token for r in records}
            self.assertEqual(len(unique_ids), 5000)
            self.assertEqual(len(unique_tokens), 5000)

            first_id = records[0].license_id
            self.assertTrue(store.update_status(first_id, "ACTIVADO"))
            self.assertTrue(store.update_status(records[1].license_id, "CANCELADO"))
            stats = store.stats()
            self.assertEqual(stats["TOTAL"], 5000)
            self.assertEqual(stats["ACTIVADO"], 1)
            self.assertEqual(stats["CANCELADO"], 1)
            self.assertEqual(stats["EMITIDO"], 4998)


if __name__ == "__main__":
    unittest.main()
