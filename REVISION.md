# Aegis Core — revisión completa paso a paso (2026-12-23)

Revisión archivo por archivo sobre las pasadas 1 y 2, auto-aprendizaje/evolución
y la corrección de crash (ver CAMBIOS.md, CAMBIOS2.md, CRASHES.md), buscando
errores y posibles errores de compilación, ejecución/crashes, lógica,
privacidad, segundo plano y UX en español. Sin commit ni push.
**No se pudo compilar** (sin Java/Android SDK en la máquina) ni probar en
teléfono: verificación estática, balance de llaves/paréntesis, simulación de
regex y validación JSON/SQLite.

Nota de cobertura: la revisión se dividió en 4 áreas. Tres se completaron
(núcleo chat/motor, datos/memoria/conocimiento, herramientas/dispositivo/
servicios). La cuarta área (UI `ui/`, manifiesto, recursos, Gradle y tests)
quedó sin revisar en esta pasada; consta como pendiente y no se afirma lo
contrario. De esa área sí consta un problema conocido: el test
`seed knowledge asset json is valid and contains 71 entries` espera
`seedVersion == 5` y el seed ahora es v6; hay que actualizar ese test.

## Núcleo chat/motor (9 archivos)
- IntentRouter/FuzzyIntentRouter: negaciones e infinitivos que ejecutaban
  (modo online, aprendizaje, Live, dispositivo) ya no ejecutan; preguntas
  informativas no ejecutan y peticiones corteses sí; URL en pregunta no se
  descarga sola; abrir app por palabra completa y primera mencionada;
  saludos/identidad en español llano.
- AgentOrchestrator: respaldos web reciben texto saneado (sin PII cruda);
  guardar resultados web exige el interruptor de auto-guardado; modo sin
  conexión manda sobre motor Auto/Gemini; caché semántica excluye más
  consultas temporales/personales; conectores no afirman «conectado» ni
  inventan destino; errores sin jerga; botón de dispositivo bloqueado ya no
  promete «Activar en Seguridad» (ahora «Ver en Seguridad»).
- GeminiEngine: cancelación no tragada en reintento JSON; errores amables en
  español sin códigos ni mensajes crudos; delimitadores de prompt a prueba de
  inyección; timeout/429 sin reintentos inútiles; parseos con topes.
- EngineCircuitBreaker: falsos positivos por subcadena corregidos.
- AppCheckInit: token debug por intent solo con formato UUID.
- AegisViewModel: 48 `launch` sin captura → `launchSafe`; doble envío y
  dobles toques serializados; búsqueda fuera del hilo principal; tope de
  mensaje con aviso; jerga visible limpiada.
- AegisRepository: mutex compartidos entre instancias; tarjetas releídas de
  BD antes de resolver (doble toque no ejecuta dos veces); flujos con
  `.catch`/`flowOn(IO)`; briefing exige permisos de WhatsApp; cola atascada
  se reintenta; historial/consulta saneados antes de Gemini; olvidar memoria
  ambigua no borra a ciegas; auditoría sin contenidos personales; importar
  con topes y restauración de recuerdos/macros; decodificación segura de
  tarjetas corruptas; textos visibles sin HITL/Air-Gap/User Twin.
- MainActivity: extras con tipo inesperado no tumban el arranque; acciones
  del widget LIVE/VOICE/EVOLVE ya no abren micrófono ni autoenvían (cualquier
  app podía mandar ese extra): piden confirmación en pantalla.

## Datos/memoria/conocimiento/vectores/evolución (27 archivos)
- Room v11 coherente; migración no intenta ALTER sobre tabla ausente.
  Segundo plano no se reactiva con el maestro apagado; TTS saneado contra
  NaN; cancelación no tragada en InfiniteBrainStore; categorías con acentos
  reconocidas; etiquetas en español llano.
- Conocimiento: compresión con topes anti zip-bomb y `end()` en finally;
  seeder no resucita fichas borradas/archivadas ni duplica; confianza NaN
  saneada; cosecha guarda texto saneado y no sobrescribe revisadas.
- Memoria: olvidar con palabras completas y empate ambiguo sin borrar;
  grafos/contexto con topes y una línea por recuerdo (sin inyección en prompt).
- Vectores: ONNX serializado con el cierre, etiqueta de modelo tras embeber,
  dimensión comprobada, caché semántica con umbral mínimo y generación.
- Evolución: reglas base de la constitución inalterables de verdad; perfil
  solo cambia con preferencia explícita; agenda no manda proyectos ni
  consultas personales a buscadores; worker con topes, re-chequeo de ajustes
  y notificación secreta; fusiones no pisan revisadas ni fingen rollback.
- Seed v6: 71 fichas, categorías válidas, ids únicos, esquema uniforme,
  textos en español llano y promesa de memoria corregida.

## Herramientas/dispositivo/servicios (19 archivos)
- SSRF cerrado en lectura de URL (redirecciones revalidadas, sin bajar a
  http, sin credenciales, hosts privados/CGNAT rechazados); consultas web
  acotadas y sin tokens en URL guardada.
- SafetyEngine: regex acotadas; «suicidio» a secas no bloquea prevención ni
  buscar ayuda, con mensaje de apoyo.
- Bóveda: exportar trunca, contraseña mínima, importación con topes; nunca
  en claro. Auditoría sin campos imitables ni datos personales.
- Teléfono: envoltorio anti-crash, auditoría sin datos personales,
  negaciones/preguntas no ejecutan, validaciones sin recortes silenciosos.
  DeviceControlBridge ya no simula como real: sin accesibilidad real dice
  «No lo ejecuté».
- «No quiero bloquear todo» ya no bloquea todo; calculadora/herramientas
  propias con límites y negaciones que no ejecutan; burbuja/voz/OCR/widget
  con fugas, carreras y promesas falsas corregidas; listener de WhatsApp
  poda caducados al conectar.

## Posibles errores vigilados (documentados, sin tocar a ciegas)
- Confianza % mostrada es fórmula, no confianza real (exige cambio modelo/UI).
- Bajar la seguridad con una frase («activa online») sin tarjeta de
  confirmación: falta tipo de tarjeta en el modelo.
- `fallbackToDestructiveMigration` sigue: migración ausente borraría datos;
  quitarlo lo convertiría en crash. Decisión de Eduardo.
- Consultas DAO sin límite: riesgo de memoria con bases grandes.
- ONNX sin modelo/vocab en assets: se usa hash-128; tokenizador sin WordPiece.
- DNS rebinding (TOCTOU) sigue posible; fijar IP rompería TLS.
- Importar bóveda puede traer confianza alta artesanal; decidir confirmación
  reforzada en UI. Diálogo de importación no avisa de sobrescritura (UI).
- Batería desconocida se muestra 100%; separadores de miles españoles se
  leen como decimal; «abre X» puede elegir la primera app parecida.
- Área UI/manifiesto/recursos/Gradle/tests sin revisar en esta pasada, con el
  test de seedVersion pendiente de actualizar a 6.

## Archivos modificados para subir (56, incluido este REVISION.md)
Núcleo (9): MainActivity.kt, viewmodel/AegisViewModel.kt,
domain/agent/{AgentOrchestrator,FuzzyIntentRouter,IntentRouter}.kt,
domain/ai/{AppCheckInit,EngineCircuitBreaker,GeminiEngine}.kt,
data/repository/AegisRepository.kt.
Datos (27): data/local/{AegisDatabase,BackgroundLearningPrefs,
InfiniteBrainStore,PreferencesManager,ResourcePreferences,SeedKnowledge}.kt,
data/model/{EvolutionModels,Models}.kt,
domain/evolution/{AegisConstitution,AutonomousEvolutionWorker,
BackgroundEvolutionScheduler,EvolutionEngine,LearningAgendaPlanner,
SelfImprovementEngine,SelfReflectionEngine,UserTwinManager}.kt,
domain/knowledge/{CompressionUtil,KnowledgeEvolutionEngine,
KnowledgeHarvester,KnowledgeSeeder}.kt,
domain/memory/{ConversationContextPruner,ConversationSummarizer,
EpisodicMemoryEngine,EpisodicMemoryGraph}.kt,
domain/vector/{HybridVectorEngine,SemanticResponseCache}.kt,
assets/aegis_seed_knowledge.json.
Herramientas (19): domain/connectors/ConnectorsManager.kt,
domain/device/{DeviceControlBridge,PhoneActionExecutor}.kt,
domain/files/FileReaderEngine.kt, domain/macros/MacrosEngine.kt,
domain/ocr/OcrIngestionEngine.kt,
domain/security/{AegisVaultManager,CryptoAuditChain,SafetyEngine}.kt,
domain/tools/{LocalToolsCoordinator,LocalToolsEngine,
SafeFormulaEvaluator,ToolForgeEngine}.kt,
domain/voice/{AegisVoiceSynthesizer,VoiceSilenceMonitor}.kt,
domain/web/PublicKnowledgeClient.kt, overlay/OverlayBubbleController.kt,
service/{FloatingBubbleService,WhatsAppNotificationListener}.kt,
widget/AegisWidgetProvider.kt.
Más REVISION.md en la raíz. Rutas Kotlin bajo
`app/src/main/java/com/example/` salvo el seed en `app/src/main/assets/`.
