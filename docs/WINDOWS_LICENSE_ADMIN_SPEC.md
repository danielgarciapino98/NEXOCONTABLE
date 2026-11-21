> **OBSOLETO**: este documento describe el sistema ECDSA anterior, ya no utilizado.
> Consulta `docs/CODIGOS_LICENCIA.md` para el sistema actual de 300 códigos locales.

# Especificación Técnica: Herramienta de Administración de Licencias (Windows) (histórico)

Esta especificación define el protocolo criptográfico offline entre la herramienta de escritorio para Windows (que custodia la **clave privada**) y la app Android **Nexo Contable** (que incluye únicamente la **clave pública**).

## 1. Algoritmo y Claves
- **Curva**: ECDSA P-256 (`secp256r1` / `prime256v1` / NIST P-256).
- **Algoritmo de firma**: `SHA256withECDSA` (firma codificada en ASN.1 DER).
- **Formato de clave pública en Android**: X.509 `SubjectPublicKeyInfo` (DER en Base64) en `LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64`.
- **Seguridad**: La clave privada **NUNCA** debe incluirse en el código fuente Android ni en el APK.

## 2. Estructura del Token de Activación
```
NEXO1.<base64UrlSinPadding(payloadJson)>.<base64UrlSinPadding(firmaDer)>
```

### Esquema JSON del Payload (UTF-8)
```json
{
  "v": 1,
  "licenseId": "NX-2026-0001",
  "business": "Comercial La Estrella",
  "deviceId": "NX-A1B2C3D4E5",
  "plan": "MONTHLY",
  "issuedAt": 1760000000000,
  "expiresAt": 1762592000000
}
```
- `deviceId`: debe coincidir con el **ID de Instalación** mostrado en `Gestión > Licencia` en el teléfono del cliente (o `"*"` para licencias transferibles).
- `issuedAt` / `expiresAt`: marcas de tiempo Unix en **milisegundos** UTC (`expiresAt > issuedAt`).
- La firma ECDSA se calcula sobre los bytes UTF-8 exactos del JSON (`payloadBytes`), **antes** de codificarlo en Base64URL.

## 3. Referencia de Generación en C# (.NET 8 / Windows)
```csharp
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

using var ecdsa = ECDsa.Create();
ecdsa.ImportPkcs8PrivateKey(privateKeyDerBytes, out _);

var payloadJson = JsonSerializer.Serialize(new {
    v = 1,
    licenseId = "NX-2026-0001",
    business = "Nombre del Negocio",
    deviceId = "NX-A1B2C3D4E5",
    plan = "MONTHLY",
    issuedAt = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(),
    expiresAt = DateTimeOffset.UtcNow.AddMonths(1).ToUnixTimeMilliseconds()
});

byte[] payloadBytes = Encoding.UTF8.GetBytes(payloadJson);
byte[] derSignature = ecdsa.SignData(
    payloadBytes,
    HashAlgorithmName.SHA256,
    DSASignatureFormat.Rfc3279DerSequence
);

static string Base64Url(byte[] data) =>
    Convert.ToBase64String(data).TrimEnd('=').Replace('+', '-').Replace('/', '_');

string token = $"NEXO1.{Base64Url(payloadBytes)}.{Base64Url(derSignature)}";
```

Para exportar la clave pública compatible con Android desde `ecdsa`:
```csharp
string androidPublicKeyBase64 = Convert.ToBase64String(ecdsa.ExportSubjectPublicKeyInfo());
```
Pega esa cadena en `LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64` antes de compilar tu APK comercial.
