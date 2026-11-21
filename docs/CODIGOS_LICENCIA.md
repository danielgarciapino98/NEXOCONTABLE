# Sistema de licencias de Nexo Contable

## Reserva de códigos

La aplicación incluye una reserva de **300 códigos** embebida en el APK (`EmbeddedLicenseCodes.kt`), ofuscada con XOR+Base64 y cifrada en DataStore con AES/GCM y Android Keystore cuando está disponible.

- El archivo privado `codigos.txt` del propietario **no** se incluye en el repositorio ni se distribuye con la app.
- Los códigos completos **nunca** se muestran en pantallas, logs, copias de seguridad ni mensajes.
- No se permite importar archivos de códigos desde la app.

## Flujo de activación

1. La licencia tiene un **período de evaluación de 7 días** desde el primer arranque.
2. Al vencer el trial (o para renovar), la app elige un **número aleatorio** de 1 a 300 que aún no haya sido usado en esa instalación.
3. La pantalla muestra solo el número, por ejemplo **50**.
4. El cliente contacta al propietario por WhatsApp (**+53 54344906**) y le indica el número.
5. El propietario le entrega el código de esa línea de su archivo privado.
6. El cliente pega el código en la app. La bóveda lo compara con el código cifrado de esa línea y activa la licencia por **un mes calendario**.

## Renovación

- Si se renueva **antes** del vencimiento, el nuevo mes se suma a la fecha vigente.
- Si se renueva **después**, el mes cuenta desde la renovación.
- Cada número solo se puede usar una vez en esa instalación; los usados persisten tras borrar caché o actualizar la app.
- Si no quedan códigos, la app lo informa claramente y nunca inventa códigos.

## Límites

El sistema funciona sin Internet y no tiene sincronización central. Por tanto, **no puede garantizar** que un mismo código no se use en dos teléfonos distintos. La protección es únicamente local por instalación.
