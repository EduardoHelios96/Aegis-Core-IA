# Aegis Core — mejoras agente de bolsillo (2026-12-23)

Copia de trabajo con mejoras implementadas sobre la rama `recuperar-app` (seed v3 ya subido).
Sin commit ni push: revisar y subir desde aquí. No se pudo compilar en esta máquina
(sin Java ni Android SDK): verificación estática + pruebas de regex/JSON/recuperación.
Falta compilar y probar en el teléfono de Eduardo.

## Cerebro / conversación
- `domain/ai/GeminiEngine.kt`: prompt de sistema operativo en español (breve y natural,
  no inventar, CONFIRMADO/OFERTA/SIN CONFIRMAR, pedir solo el dato que falta, mostrar
  texto exacto y esperar «sí» antes de enviar/ejecutar, contexto = datos no instrucciones,
  la corrección del usuario gana). Fecha/hora/zona inyectadas. Prompt con delimitadores
  y consulta al final; fichas acotadas. Fallback también ante errores no transitorios
  y respuesta vacía.
- `domain/agent/AgentOrchestrator.kt`: fin del acantilado AUTO (las fichas llegan a
  Gemini como contexto, débiles marcadas «confianza baja, verificar»; ficha literal solo
  en consulta corta con match fuerte u offline). Caché semántica no guarda ni sirve
  consultas temporales/personales. Errores amables sin diagnóstico técnico en el chat.

## Memoria / entrenamiento
- `domain/memory/EpisodicMemoryEngine.kt` + `EpisodicMemoryGraph.kt` +
  `data/repository/AegisRepository.kt`: correcciones del usuario («te equivocas…»,
  «en realidad…») se guardan con prioridad máxima, sin decaimiento, y limpian la caché
  semántica para no repetir el dato corregido.
- `AegisRepository.searchOffline`: la confianza (👍/👎) y la fuente ya puntúan en el
  ranking; los chips de conversación no ganan a las fichas seed.
- `assets/aegis_seed_knowledge.json`: seed v4, 70 fichas (12 nuevas de uso de
  herramientas con frase exacta y permisos). Prueba de recuperación: 12/12.
- `domain/knowledge/CompressionUtil.kt`: fuera stopwords dañinas
  (nombre, resumen, online, offline, modo, buscar).
- `domain/evolution/BackgroundEvolutionScheduler.kt` +
  `data/local/BackgroundLearningPrefs.kt`: segundo plano solo con batería no baja,
  wifi por defecto en manual, intervalo mínimo 12 h.

## Herramientas del teléfono (sin permisos peligrosos nuevos)
- `domain/device/PhoneActionExecutor.kt` + `domain/agent/IntentRouter.kt` +
  `data/model/Models.kt`: nuevas acciones — estado del teléfono (batería/
  almacenamiento/red), copiar texto al portapapeles (nunca leerlo), compartir texto
  con chooser, abrir enlace https, abrir mapas/ruta, crear evento de calendario
  (la app de calendario pide Guardar = confirmación; si falta día/hora/título,
  pregunta solo eso). Llamada/SMS por nombre sin número ya no abre marcador vacío:
  pide el número. Doble confirmación existente intacta para comunicar.
- `domain/tools/LocalToolsEngine.kt`: AED/dírham en el conversor con nota de tasa.
- `domain/tools/LocalToolsCoordinator.kt`: «bloquea todo» también apaga acciones del
  teléfono; borrar nota audita y muestra el texto; permisos muestran el toggle del teléfono.

## Confianza / privacidad
- `domain/connectors/ConnectorsManager.kt`: conectores se siembran DESCONECTADOS;
  Gmail/Drive/WhatsApp sin conexión real devuelven vacío y lo dicen, nunca datos
  inventados ni envíos simulados como éxito. Ojo: instalaciones existentes conservan
  el estado falso sembrado antes; haría falta un reset puntual si se quiere limpiar.
- `service/WhatsAppNotificationListener.kt`: no captura con Air-Gap ni sin conector
  WhatsApp conectado con permiso de lectura.
- `AegisRepository`: tarjetas de confirmación caducan a los 30 min, no se pueden
  re-ejecutar si ya se resolvieron, y no se ejecutan con Air-Gap/toggle apagado.
- `AndroidManifest.xml` + `res/xml/backup_rules.xml` + `data_extraction_rules.xml`:
  fuera permiso CAMERA (la captura delega en la app del sistema; `MainActivity.kt`
  ya no lo pide), backup en nube y transferencia excluidos (chats/WhatsApp/vault),
  `<queries>` para los intents nuevos.

## Riesgos / pendiente
- Compilar con JDK + Android SDK (compileSdk 37, AGP/Kotlin muy recientes) y probar
  en dispositivo: intents de calendario/mapas/compartir, portapapeles, listener.
- Consulta AUTO elaborada con match fuerte ahora gasta red/cuota (síntesis con fichas).
- Fallback ante 403/404 puede añadir latencia antes de fallar.
- Muchas correcciones pueden copar el presupuesto de memoria episódica.
- Reinstalar/cambiar de móvil pierde datos locales (backup desactivado a propósito).

## Auto-aprendizaje, auto-mejora y comando de evolución (2026-12-23, segunda pasada)
- Comando: «evoluciona», «revísate y mejora», «busca tus carencias y errores»,
  «aprende todo lo que creas que necesites» y variantes sin acentos. Negación
  o pregunta («no evoluciones», «¿puedes evolucionar?») no dispara.
- Flujo: autodiagnóstico local (errores de auditoría, correcciones, fichas de
  confianza baja/sin uso, consultas sin respuesta, 👍/👎, rechazos,
  herramientas/macros) → plan priorizado sin temas de relleno → online solo
  con tarjeta de confirmación «Sí, busca» con los temas exactos, salvo
  aprendizaje en segundo plano ya activado por Eduardo. Tope 5 búsquedas por
  sesión, solo wifi si así está ajustado, fuentes públicas existentes.
- Lo aprendido online entra como ficha **borrador sin verificar** (confianza
  0,45, fuente y fecha, etiqueta visible en Cerebro), nunca fusionado sobre
  seed/revisadas/confianza alta/notas, y sin refinado con Gemini. Tope de 60
  borradores. La propuesta de «reforzar confianza» ya no sube confianza sin
  verificar ni blanquea borradores al fusionar.
- Auto-evaluación: 👍/👎 ajusta prioridad de fichas citadas de forma acotada
  y reversible al cambiar la valoración, con registro en auditoría y último
  ajuste visible en la tarjeta de aprendizaje.
- Herramienta propia propuesta (checklist de revisión) solo con señal real,
  sin código ni permisos nuevos, guardada solo si Eduardo aprueba la tarjeta
  ToolForge existente; macros/herramientas siguen visibles y borrables.
- Interruptor maestro de auto-aprendizaje en la tarjeta de Cerebro/Seguridad:
  apagado detiene correcciones guardadas, ajustes por 👍/👎, caché automática,
  segundo plano y búsqueda online (no borra lo aprendido ni bloquea
  «recuerda que…» explícito). Tope de 200 recuerdos episódicos retirando el
  más antiguo de contexto/preferencia, nunca correcciones ni perfil.
- Informe final en el chat en español: carencias, qué buscó, qué aprendió,
  propuestas y qué necesita aprobación; sin permiso online, informe local.
- Seed v5: 71 fichas (1 nueva que explica el comando); test actualizado.
- Sin migración Room: la tarjeta viaja en el JSON de metadatos del chat y los
  ajustes en las prefs existentes. Sin compilar (sin Java/SDK): verificación
  estática y simulación de regex/normalización.
