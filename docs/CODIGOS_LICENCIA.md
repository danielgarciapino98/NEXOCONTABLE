# Sistema de licencias por códigos locales (Nexo Contable)

## Archivo privado del propietario

`codigos.txt` contiene 300 líneas con el formato:

```
<n>. <código de 16 caracteres alfanuméricos>
```

- `<n>` va del 1 al 300, sin saltos ni repetidos.
- El código tiene exactamente 16 caracteres `[A-Za-z0-9]`.
- El archivo **no** se incluye en el repositorio ni en el APK, y **no** se envía a servicios externos.

## Flujo en la app

1. El administrador importa el archivo desde `Gestión > Licencia` (también disponible en la pantalla de bloqueo).
2. La app valida las 300 líneas, detecta duplicados, líneas inválidas y números faltantes.
3. Los códigos se guardan cifrados (AES/GCM con clave de Android Keystore) en `nexo_license_prefs`, separado de la base de datos comercial.
4. Cada renovación solicita un número aleatorio no usado. La UI muestra solo el número (por ejemplo, `50`), nunca el código.
5. El propietario copia el código de esa línea de su archivo privado y lo pega en la app.
6. La app compara el valor pegado con el código cifrado de esa línea; si coincide, activa un mes calendario y marca el número como usado.
7. Si se renueva antes del vencimiento, el nuevo mes se suma a la fecha vigente. Si ya venció, el mes cuenta desde la renovación.
8. Si no quedan códigos, se muestra un mensaje claro. Nunca se inventan códigos.

## Seguridad y límites

- Un número usado no puede repetirse en la misma instalación; reimportar el archivo no reinicia los usados.
- Los códigos no aparecen en pantallas, mensajes, logs ni copias de seguridad.
- Borrar la caché de la app no elimina la licencia (DataStore está en almacenamiento interno).
- **No existe protección global contra el uso del mismo código en dos teléfonos**: no hay servidor de sincronización. La garantía es únicamente local por instalación.
- El período de evaluación es de 7 días desde el primer arranque.
