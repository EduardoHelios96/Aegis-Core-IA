# Aegis Core — crash al preguntar (2026-12-23)

Síntoma: Eduardo compiló con las mejoras 1 y 2 y la app se cierra con
cualquier pregunta, también un simple «hola». Sin logcat.

## Causa más probable

El camino de «hola» es cortísimo (insert del mensaje en Room → router →
saludo → insert de la respuesta → render) y casi no cambió con las mejoras:
Gemini, RAG, herramientas y teléfono quedan descartados para ese síntoma.
Lo que convierte cualquier fallo puntual en cierre total es que **ningún
paso común capturaba excepciones**: `sendMessage` tenía `try/finally` sin
`catch` dentro de `viewModelScope.launch`, `initializeIfNeeded()` igual, y
los flows de mensajes/conectores/auditoría no tenían `.catch`.

La causa raíz puntual más probable es la **base de datos heredada**: Room
v10 con `fallbackToDestructiveMigration` solo cubre cambio de versión; si
la BD instalada tiene la misma versión 10 pero esquema distinto (columnas
como `uiMetaJson`, `planStepsJson`, etc. sin migración que las añada),
Room lanza `IllegalStateException` al primer acceso — es decir, al primer
insert al preguntar, o en el seed v5 al abrir. Secundarias: scroll de la
LazyColumn fuera de rango al aparecer la respuesta, WorkManager eager al
crear el ViewModel, y post-respuesta sin red (XP/widget/auditoría).

Diagnóstico sin logcat: si al reabrir no está el «hola», el fallo es
insert/BD; si están pregunta y respuesta, es render/scroll. Si borrar
datos de la app lo arregla, era la BD heredada.

## Correcciones

### Red de seguridad del chat
- `viewmodel/AegisViewModel.kt`: `sendMessage` captura `Exception`
  (relanza `CancellationException`), loguea con tag `AegisViewModel`,
  orb en ERROR y toast amable en español con detalle resumido. Los 3
  `launch` de `init` capturan igual. Una pregunta ya no cierra la app.
- `ui/screens/AgentScreen.kt`: autoscroll con índice acotado a
  `totalItemsCount`, espera un frame y `runCatching`.

### Inicialización y datos
- `data/repository/AegisRepository.kt`: cada paso de
  `initializeIfNeeded()` en `runStepCatching` (seed/widget/evolución
  nunca tumban la app); constitución y UserTwin protegidos en cada
  turno; `awardXp()` protegido entero; flows con `.catch` que emiten
  lista vacía; fichas/mensajes corruptos se descartan de uno en uno
  (`toUiOrNull`) en vez de tumbar la lista.
- `data/local/AegisDatabase.kt`: versión 11 con `MIGRATION_10_11`
  idempotente (`PRAGMA table_info` antes de cada `ALTER`) que añade las
  columnas de `chat_messages` que puedan faltar (`sender`, `content`,
  `engineBadge`, `timestampMs`, `planStepsJson`, `sourcesCitedCsv`,
  `pendingActionJson`, `safetyFlagsCsv`, `uiMetaJson`) sin tocar los
  mensajes guardados. Migraciones 5→6 y 7→8 también idempotentes.
  Verificado con simulación SQLite (BD antigua, tabla inexistente,
  doble pasada).
- `domain/knowledge/CompressionUtil.kt`: `decompress` corta si
  `inflate` devuelve 0 (antes: bucle infinito con payload corrupto).
- `domain/vector/HybridVectorEngine.kt`: `embedText` captura
  `Throwable` (salvo cancelación) y cae al embedding hash.

### Herramientas y sistema
- `domain/connectors/ConnectorsManager.kt`: `logAudit` nunca lanza.
- `domain/tools/LocalToolsCoordinator.kt` y
  `domain/device/DeviceControlBridge.kt`: envoltorios con respuesta de
  error amable en español.
- `service/WhatsAppNotificationListener.kt`: `onNotificationPosted`
  entero en `runCatching`.
- `service/FloatingBubbleService.kt`: cerrar burbuja con
  `PendingIntent.getForegroundService` en API 26+.
- `domain/evolution/BackgroundEvolutionScheduler.kt`: `runCatching` en
  programar/cancelar/ejecutar y fallback `emit(false)` si WorkManager
  no está inicializado.
- `widget/AegisWidgetProvider.kt`: `runCatching` en update/refresh.

## Verificación y límites

Sin compilador (sin Java/Android SDK) ni teléfono: revisión estática,
balance de llaves, tipos contrastados y simulación SQLite de las
migraciones. Pendiente: compilar y probar en el teléfono, en particular
que una instalación v10 con chat previo abra y responda a «hola» tras
migrar a v11. Si algo siguiera fallando, ahora la app responde con un
mensaje de error visible (y stacktrace en logcat, tag `AegisViewModel`)
en vez de cerrarse, lo que permite diagnosticar la causa exacta.

## Archivos modificados para subir (14)

- `CRASHES.md`
- `app/src/main/java/com/example/viewmodel/AegisViewModel.kt`
- `app/src/main/java/com/example/ui/screens/AgentScreen.kt`
- `app/src/main/java/com/example/data/repository/AegisRepository.kt`
- `app/src/main/java/com/example/data/local/AegisDatabase.kt`
- `app/src/main/java/com/example/domain/knowledge/CompressionUtil.kt`
- `app/src/main/java/com/example/domain/vector/HybridVectorEngine.kt`
- `app/src/main/java/com/example/domain/connectors/ConnectorsManager.kt`
- `app/src/main/java/com/example/domain/tools/LocalToolsCoordinator.kt`
- `app/src/main/java/com/example/domain/device/DeviceControlBridge.kt`
- `app/src/main/java/com/example/service/WhatsAppNotificationListener.kt`
- `app/src/main/java/com/example/service/FloatingBubbleService.kt`
- `app/src/main/java/com/example/domain/evolution/BackgroundEvolutionScheduler.kt`
- `app/src/main/java/com/example/widget/AegisWidgetProvider.kt`
