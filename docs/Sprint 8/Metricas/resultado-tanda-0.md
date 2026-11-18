# Resultado de ejecución — Tanda T0 de métricas V1

Fecha: 2026-11-18. **Estado: COMPLETA (documental).**

Referencias: [plan y contrato técnico §6.1](plan-implementacion-metricas-v1.md), [prompt de ejecución](../../../PROMPT_EJECUTAR_TANDA.md) y [guía del repositorio](../../../AGENTS.md).

## Alcance ejecutado y límites

Se convirtió el diseño funcional de D01/D02 en contratos técnicos, límites, política temporal, seguridad y ejemplos de aceptación para T1–T5. D03 permanece eliminada: la navegación pública del personal cuenta igual que la de cualquier visitante.

No se crearon clases, migraciones ni tests. No se modificaron configuración, autenticación, catálogo ni frontend. No se habilitó captura ni se inició T1. El estado COMPLETA se refiere al diseño documental, no a una función disponible.

## Revisión previa y precondiciones

Se inspeccionaron T0, §2/§5/§6 y los puntos de integración del plan; el prompt de ejecución y AGENTS.md; las partes del modelo inicial referidas a métricas; controlador/servicio público de productos; filtro JWT, validación de sesión y configuración de seguridad; cliente HTTP, endpoints, servicio público, layout y efecto de carga del catálogo; pruebas existentes de JWT, HTTP de productos y servicios frontend; guía e2e y listado de migraciones.

La revisión comprobó por lectura, sin ejecutar la aplicación:

- El buscador actual navega por URL y el catálogo carga por cambios de sus parámetros. Dos envíos iguales necesitan identidad adicional para volver a consultar.
- El servicio de catálogo usa transacción de lectura y ya limita `q` a 160 unidades UTF-16 después de `strip()`; el DTO contiene `totalElements`.
- `publicService` usa `retryAuth:false`; `apiClient` dispone de CSRF, renovación CSRF y `Retry-After`. CORS todavía no admite las cabeceras propuestas de métricas.
- El filtro JWT rechaza credenciales inválidas también en las rutas públicas seleccionadas. Las pruebas privadas inspeccionadas esperan 401 en `/api/auth/me`; deben conservarse.
- V1–V14 existen; no se reservó ni creó V15. La versión siguiente se comprobará al ejecutar T1.
- La guía e2e describe infraestructura real aislada y fallo explícito cuando falta navegador/Docker. La prueba HTTP de productos inspeccionada usa H2: su existencia no acredita MySQL.

Se amplió la revisión al validador de sesiones porque sus excepciones determinan qué rechazos pueden tratarse como anonimato; también al filtro de logging para verificar que el contrato de métricas no introduzca términos ni referencias en logs ordinarios. El filtro registra la URI sin query, pero no se verificó configuración de logs del entorno de destino.

Git mostraba la carpeta Métricas y un documento Postman ajeno como archivos no rastreados al comenzar. No se alteró ese documento ni se incorporaron archivos a staging. Al ser nuevo para Git el plan recibido, su revisión no puede depender solamente de `git diff` de archivos rastreados.

## Cambios realizados y decisiones

Se añadió §6.1 al plan como contrato normativo que concreta las propuestas originales, sin eliminarlas. Se actualizaron estado global, fila T0, checklist, resultado de ejecución y resumen final.

Decisiones confirmadas por el responsable durante la planificación:

1. Navegadores modernos con Web Locks y almacenamiento compartido fiable; omitir captura cuando falten esas capacidades.
2. Reintento automático acotado de la búsqueda vigente hasta cinco minutos, cancelable al cambiar de acción o salir.

Decisiones técnicas previstas dentro del alcance de T0 y explicitadas en el contrato:

- Cookie HttpOnly independiente, bootstrap idempotente y confirmación antes del primer conteo; recuperación del bootstrap mediante secreto cifrado temporal, separado de autenticación.
- Actividad real visible, coordinación entre pestañas, caducidad exacta de 30 minutos, entrega tardía y renovación de cookie impulsada por actividad.
- UUID de búsqueda por envío, cabeceras opcionales y registro del resultado real después de completar lectura del catálogo; DTO sin ejecución ni consulta duplicada.
- Escritura de ingestión aislada en otra transacción/pool acotado; fallos de métricas no revierten búsqueda ni disparan refresh/logout.
- Contratos HTTP y firmas, normalización que distingue `ñ`, claves SQL e índices, deduplicación y jerarquía histórica, cuotas, cola y limpieza.
- Lista exacta de rutas/métodos con anonimato ante credencial inválida; rechazos tipados para no ocultar errores internos; CSRF y permisos privados preservados.
- Respuesta del reporte con cobertura, rankings y distribuciones; asignación de trabajo a T1–T5.
- Dieciocho escenarios A01–A18 con entradas concretas y resultados esperados.

**Diferencias respecto del plan:** ninguna ampliación funcional. Bootstrap/confirmación, cifrado temporal y pool de ingestión son mecanismos concretos del diseño solicitado en T0; requieren implementación y pruebas en T1. Se agregó este informe separado a pedido del responsable, además de actualizar el documento vivo exigido por el prompt.

## Hallazgos y registro de incidentes

No hubo tests funcionales ejecutados ni fallos de implementación durante T0. Los siguientes son hallazgos de inspección, no incidentes descubiertos mediante una suite fallida:

| Hallazgo | Consecuencia y resolución documental |
| --- | --- |
| Misma URL no representa un nuevo submit. | Acción en memoria independiente de URL; reintentos conservan ID. A03/A04 verifican el contrato en T1/T2. |
| Lectura de catálogo transaccional `readOnly`. | Fachada posterior a lectura y escritura en otro bean `REQUIRES_NEW`; no auto-invocación transaccional. A16 cubre aislamiento. |
| Rechazos de sesión usan `IllegalArgumentException`. | T1 debe tipar ramas conocidas y no ampliar indiscriminadamente el catch público. A12/A13 cubren seguridad. |
| Cookie puede fallar aunque haya respuesta de bootstrap. | No contar hasta recepción confirmada de cookie; A01/A02/A09 cubren concurrencia, pérdida y bloqueo. |
| Renovación de cookie y limpieza pueden cortar sesiones largas. | Renovar bajo bloqueo con actividad; limpieza ligada a última actividad y margen de entrega, no antigüedad de creación. A17 cubre persistencia. |

No se modificó código productivo, tests, configuración ni migraciones para resolverlos. Su resolución es de contrato; validación ejecutada: **PENDIENTE en T1–T5**.

## Verificación de T0

**Tests planificados en T0:** definir ejemplos ejecutables futuros, no crear ni ejecutar suites. Se documentaron A01–A18, incluyendo todos los casos exigidos: pestañas simultáneas, submits iguales, medianoche, jerarquía ya visitada, límite de 30 minutos, respuesta perdida, cookie bloqueada, personal, credenciales vencidas, continuidad login/logout y permisos privados.

**Verificaciones documentales:** lectura de archivos relacionados; existencia de los dos documentos; enlaces relativos locales resolubles; 18 IDs de escenario únicos; checklist de T0 marcado y las cinco tandas posteriores pendientes; delimitación de rutas y políticas coherente con el alcance; revisión de estado Git y ausencia de cambios rastreados ajenos.

Comprobación PowerShell ejecutada mediante `Get-Content`, expresiones regulares y `Test-Path`: ambos documentos presentes, 18 escenarios/18 IDs únicos, 5 resultados `PENDIENTE DE EJECUCIÓN` correspondientes a T1–T5 y 0 enlaces locales rotos. Resultado: correcto. `git diff --check` terminó con código 0; su alcance es limitado porque los documentos de Métricas aún no están rastreados. `git status --short` conservó las dos entradas no rastreadas iniciales: carpeta Métricas y documento Postman ajeno, sin cambios rastreados adicionales.

**Tests ejecutados:** ninguno unitario, de integración, seguridad, concurrencia o regresión. No se ejecutaron Maven, npm test, lint ni build porque no hubo cambios de código y T0 prohíbe crear tests. No hay suites exitosas ni fallidas que reportar; tampoco se presenta la inspección como un PASS funcional.

## Pruebas faltantes y riesgos residuales

| Comportamiento no probado | Motivo / riesgo e impacto | Tratamiento |
| --- | --- | --- |
| Cookie real, Web Locks, cierre abrupto, reloj y dos pestañas. | T0 documental; riesgo de duplicar o perder sesiones al integrar y de subregistro en navegadores incompatibles. | Implementar A01/A02/A07–A10/A15 en T1/T2 y navegador real en T5. |
| SQL, concurrencia, aislamiento, límites y limpieza. | No existe implementación de T1; un diseño consistente puede fallar con MySQL real, degradar latencia o eliminar marcas prematuramente. | A14/A16/A17 más suites MySQL T1/T3/T5; evaluar consultas e índices con datos representativos. |
| Seguridad pública y permisos privados. | Solo inspección; un catch demasiado amplio podría ocultar fallos o alterar autenticación. | Pruebas JWT y HTTP A12/A13 en T1, reportes en T3 y recorrido T5. |
| Captura de búsquedas repetidas, cancelación y regresión. | No se cambió React; StrictMode y respuestas fuera de orden aún pueden producir errores al implementar. | A03/A04/A16, pruebas frontend T2; regresión de catálogo, carrito y WhatsApp. |
| Historia, cobertura y presentación. | T3/T4 pendientes; cifras correctas podrían mostrarse con etiquetas/rangos incorrectos. | Pruebas de historia/períodos y panel más aceptación numérica T5. |
| Entorno de destino, cifrado y rendimiento. | Sin despliegue ni carga real; claves, proxy, cookies, clocks y pools no validados allí. | Configuración documentada y validación operativa T5; comprobación de destino tras despliegue autorizado. |

Se acepta por contrato pérdida acotada al cerrar/recargar, fallos de captura y ausencia de cookie fiable. Los límites no eliminan falsificación ni bots; el límite de bootstrap puede afectar redes compartidas. Los términos pueden contener datos personales introducidos por visitantes: no registrar texto completo en logs, mantener reportes protegidos y retención acordada. No se declara aceptado ningún riesgo adicional por el mero cierre documental.

## Cierre de tanda

- [x] D01/D02 concretadas y D03 eliminada del diseño de exclusión.
- [x] Rutas públicas, credenciales inválidas y permisos privados especificados.
- [x] Contratos, caducidades, límites y ejemplos concretos documentados.
- [x] Acuerdos funcionales preservados y asignación a tandas actualizada.
- [x] Documento vivo e informe de resultado completados.
- [x] Ausencia de pruebas funcionales y riesgos residuales declarados.
- [x] T1–T5 no iniciadas; captura no habilitada.

**Decisiones pendientes descubiertas:** ninguna bloqueante para cerrar T0. Si T1 descubre una incompatibilidad que obligue a cambiar arquitectura o contrato, detener la parte afectada y registrar `DECISIÓN PENDIENTE` conforme al prompt.

**Archivos modificados:** `plan-implementacion-metricas-v1.md` y este `resultado-tanda-0.md`, ambos dentro de esta carpeta.

Antes de autorizar T1, el responsable debe revisar especialmente el protocolo de cookie/confirmación, la recuperación cifrada de bootstrap, el aislamiento de escritura, los límites iniciales y la lista de rutas con tratamiento de credenciales inválidas. T0 no acredita que esos mecanismos ya funcionen. La siguiente tanda requiere autorización explícita.
