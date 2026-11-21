package com.example.core

/**
 * Texto legal oficial de Nexo Contable.
 * Se muestra literalmente en la aplicación; no se envía a ningún servicio externo.
 */
object LegalContent {
  const val CONTACT_NAME = "Daniel Garcia Pino"
  const val CONTACT_PHONE = "+53 54344906"
  const val CONTACT_WHATSAPP_URL = "https://wa.me/5354344906"

  const val HEADER = """
    NEXO CONTABLE
    Política de privacidad, derechos de autor y condiciones de uso

    Titular y responsable de la aplicación: Daniel Garcia Pino
    Contacto por WhatsApp: +53 54344906
    Fecha de publicación: 21 de noviembre de 2026
    Aplicación: Nexo Contable
  """.trimIndent()

  const val PRIVACY = """
    1. POLÍTICA DE PRIVACIDAD

    1.1. Compromiso con la privacidad

    Nexo Contable es una aplicación diseñada para facilitar la administración de pequeños negocios mediante herramientas de control de ventas, compras, inventario, caja, gastos, ingresos y reportes.

    La privacidad de los usuarios es importante. El objetivo es que cada usuario pueda administrar la información de su negocio con la mayor seguridad y confidencialidad posible.

    1.2. Recopilación de información

    La aplicación puede almacenar información introducida por el usuario, incluyendo:

    - Datos de productos, precios y existencias.
    - Registro de ventas y compras.
    - Información de proveedores.
    - Gastos, ingresos y movimientos de caja.
    - Historial de operaciones y cierres de turno.
    - Configuraciones de la aplicación.
    - Información necesaria para la activación y renovación de la licencia.

    La información se utiliza exclusivamente para proporcionar las funciones de administración y control del negocio.

    1.3. Almacenamiento y tratamiento de datos

    Nexo Contable está diseñada para trabajar de manera local en el dispositivo del usuario, sin necesitar una cuenta en línea para las operaciones habituales.

    Los datos del negocio se almacenan localmente en el dispositivo, de acuerdo con la implementación de la aplicación.

    El usuario es responsable de proteger su dispositivo, establecer medidas de seguridad y conservar copias de respaldo de su información cuando estas funciones estén disponibles.

    1.4. Compartición de información

    El titular de Nexo Contable no vende ni comercializa la información privada de los usuarios.

    La información almacenada localmente no se comparte con terceros de manera automática, siempre que la versión instalada funcione conforme al diseño local y no incorpore servicios externos de sincronización, analítica o transmisión de datos.

    Si en futuras versiones se incorporan servicios externos, esta política deberá actualizarse para explicar qué información se transmite y con qué finalidad.

    1.5. Seguridad

    Se procurará implementar medidas técnicas razonables para proteger la información almacenada, incluyendo mecanismos de seguridad del dispositivo y protección de datos sensibles cuando corresponda.

    Ningún sistema informático puede garantizar una seguridad absoluta. Por ello, se recomienda mantener el dispositivo protegido y realizar respaldos periódicos.

    1.6. Responsabilidad del usuario

    El usuario es responsable de la información que introduce en la aplicación, de su exactitud y de mantener protegidos sus datos de acceso y su dispositivo.

    1.7. Actualizaciones de esta política

    Esta política podrá actualizarse cuando se incorporen nuevas funciones o cambien las características de funcionamiento de Nexo Contable.

    Las modificaciones importantes deberán comunicarse mediante los medios disponibles de la aplicación o sus canales oficiales.
  """.trimIndent()

  const val COPYRIGHT = """
    2. DERECHOS DE AUTOR Y PROPIEDAD INTELECTUAL

    © 2026 Daniel Garcia Pino. Todos los derechos reservados, respecto de los elementos originales de Nexo Contable que sean titularidad de su autor.

    Nexo Contable es un desarrollo de software destinado a la administración y gestión de pequeños negocios.

    El nombre, identidad visual, diseño original, organización de sus interfaces, textos, elementos gráficos y código fuente original de la aplicación están protegidos por las disposiciones aplicables sobre propiedad intelectual y derechos de autor, en la medida en que correspondan al titular.

    Queda prohibido, sin autorización previa y expresa del titular, copiar, reproducir, distribuir, modificar, comercializar o publicar los elementos protegidos de la aplicación, total o parcialmente, salvo en los casos permitidos por la legislación aplicable.

    La adquisición de una licencia de uso no supone la transferencia de la propiedad intelectual ni de los derechos de autor de la aplicación.

    2.1. Componentes de terceros

    Nexo Contable puede utilizar bibliotecas, herramientas o componentes de software desarrollados por terceros.

    Dichos componentes pertenecen a sus respectivos autores y se encuentran sujetos a sus propias licencias y condiciones de uso.

    Esta declaración no pretende reclamar derechos exclusivos sobre componentes de terceros ni sobre tecnologías de código abierto utilizadas legítimamente.

    2.2. Titularidad

    Autor y titular de los derechos sobre los elementos originales de la aplicación:

    Daniel Garcia Pino.
  """.trimIndent()

  const val TERMS = """
    3. CONDICIONES GENERALES DE USO

    El usuario se compromete a utilizar Nexo Contable de manera legítima y exclusivamente para los fines previstos.

    La aplicación es una herramienta de apoyo administrativo. Sus cálculos y reportes deben ser revisados por el usuario, quien conserva la responsabilidad sobre sus registros comerciales, contables y financieros.

    El titular no garantiza que la aplicación sustituya los servicios de un contador, asesor financiero o profesional especializado.

    El usuario debe conservar copias de seguridad de sus datos y verificar los resultados de sus operaciones.

    No se permite utilizar la aplicación para actividades ilícitas, alterar sus mecanismos de licencia o distribuir copias no autorizadas de los elementos protegidos.
  """.trimIndent()

  const val CONTACT = """
    4. CONTACTO Y SOPORTE

    Para consultas, sugerencias, reportes de errores, solicitudes de soporte técnico o cuestiones relacionadas con la privacidad y los derechos de autor, puedes comunicarte con el titular.

    Responsable: Daniel Garcia Pino

    WhatsApp: +53 54344906

    Contacto directo:

    https://wa.me/5354344906
  """.trimIndent()

  const val CLOSING = """
    5. DECLARACIÓN FINAL

    Nexo Contable nace con el propósito de ofrecer una herramienta práctica, accesible y confiable para ayudar a los pequeños negocios a organizar y controlar sus operaciones.

    El respeto a la privacidad, la protección de la información y el reconocimiento de la propiedad intelectual constituyen principios fundamentales de este proyecto.

    © 2026 Daniel Garcia Pino. Todos los derechos reservados sobre los elementos originales de Nexo Contable.
  """.trimIndent()

  val ABOUT: String = HEADER + "\n\n" + CLOSING
}
