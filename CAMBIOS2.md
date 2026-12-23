# Aegis Core — segunda pasada: errores, mejoras y auto-aprendizaje (2026-12-23)

Sobre la copia `mejoras/` (ya subida a GitHub). Sin commit ni push.
**No se pudo compilar** (sin Java ni Android SDK en la máquina) ni probar en
teléfono: verificación estática, simulación de regex y validación JSON.
Falta compilar y probar en el dispositivo de Eduardo.

## Errores graves corregidos
- **Bóveda en claro**: si Keystore/EncryptedSharedPreferences fallaba, los
  secretos se guardaban sin cifrar en silencio. Ahora la bóveda queda
  indisponible y avisa en español. Cabeceras de respaldo manipuladas ya no
  crashean; importación acotada y saneada.
- **Seguridad de archivos**: si SafetyEngine bloqueaba un archivo/URL, se
  devolvía igualmente el texto crudo. Ahora fail-closed: bloqueado = sin texto.
- **SSRF por redirección** en conocimiento público: redirecciones manuales
  revalidadas (máx. 3), sin degradación https→http, hosts privados/locales y
  formas numéricas raras rechazados, credenciales embebidas rechazadas.
- **Neutralización anti prompt-injection** no funcionaba con mayúsculas/acentos;
  ahora sí. Máscaras extra (Bearer, github_pat_, xox*-, AKIA, DNI/IBAN).
- **Comandos por negación/pregunta**: «no enciendas la linterna», «¿cómo se
  llama a emergencias?» o «no bloquees todo» ejecutaban la acción. Guarda de
  negación/pregunta en acciones del teléfono y herramientas locales.
- **Borrar nota sin confirmación** → dos pasos con el texto visible.
  Ampliar un conector a solo lectura también exige tarjeta de confirmación.
- **Burbuja flotante**: crash si paraba sin startForeground; minimizar no
  paraba el micrófono (seguía escuchando); vista fantasma si fallaba addView.
- **Vectores ONNX**: primer vector etiquetado con modelo equivocado; sin
  vocab.txt real ya no se presentan embeddings hash como MiniLM; fallos ONNX
  desactivan la sesión en vez de contaminar la caché.
- **Evolución**: ciclos solapados (doble red), REPLACE cancelaba el ciclo en
  curso, propuestas aprobadas sin hacer nada (éxito simulado), constitución
  reescribible vía importación JSON, consultas con datos personales saliendo a
  buscadores en segundo plano.
- **Batería 0%** no activaba modo ECO ni freno térmico; capacidad desconocida
  se convertía en 0% falso.
- Calculadora/fórmulas: stack overflow con paréntesis, round() que crasheaba,
  exp() recortado en silencio dando números falsos, NaN/Infinity aceptados.
- Alarmas 99:99→23:59 en silencio, «7 de la tarde»=07:00, volumen que subía
  ante dirección desconocida, abrir app vacía abría Spotify, tel:/mailto: con
  inyección por fragmento/parámetros, portapapeles sin límite.
- OCR retenía la Activity y tras close() quedaba muerto; voz perdía frases
  antes de inicializar y apagaba isSpeaking con frases en cola; widget con
  PendingIntent que heredaba extras entre botones; macros con paso corrupto
  convertido en «enviar orden al chat».
- Auditoría ya no guarda consultas/destinos (datos personales) ni secretos.
- Test stale corregido (seed v5/71) y 11 tests JVM nuevos (ScopeAuditTest).

## Mejoras por ámbito
- **UX/UI en español llano**: fuera jerga (HITL, User Twin, Rollback,
  WorkManager, BM25, Air-Gap…) y promesas falsas («Leer Gmail», «CONECTADO»
  sin conexión real, control por accesibilidad inexistente). Confirmación
  antes de borrar/archivar/deshacer en todo. Atrás vuelve a Agente en vez de
  cerrar la app. Estados vacíos/de carga, borrador del chat que sobrevive a
  rotación, importación de respaldos fuera del hilo principal.
- **Accesibilidad**: contentDescription y roles en interruptores/chips/botones,
  objetivos ≥48dp, contraste de texto atenuado ≥4,5:1, tipografía mínima
  legible, toasts anunciados por TalkBack.
- **Rendimiento/batería**: límites de tamaño en notas, portapapeles, archivos,
  OCR, herramientas y macros; segundo plano con batería/wifi y sin duplicados.

## Auto-aprendizaje y comando de evolución (nuevo)
Frases: «aprende todo lo que creas que necesites», «evoluciona»,
«revísate y mejora», «busca tus carencias y errores» (con/sin acentos;
«no evoluciones» no dispara).

1. Autodiagnóstico local sin red: errores/bloqueos (7 días), correcciones,
   fichas de confianza baja/sin uso/borradores, consultas sin buena respuesta,
   👍/👎, propuestas rechazadas, herramientas/macros. Si un registro no
   existe, lo dice; no inventa métricas.
2. Plan priorizado sin temas de relleno (máx. 5 búsquedas por sesión).
3. Online solo con permiso: tarjeta «¿BUSCO ESTO FUERA?» con temas/motivos/
   fuentes exactos y botones Sí/No, salvo que Eduardo tenga activado el
   aprendizaje en segundo plano (su ajuste explícito). Revalida al aprobar:
   caducidad 30 min, Air-Gap, offline, solo-wifi, interruptor maestro.
4. Lo aprendido entra como **ficha borrador sin verificar** (confianza 0,45,
   fuente y fecha, etiqueta visible en Cerebro), nunca fusionada sobre fichas
   seed/revisadas/confianza alta/notas del usuario, nunca sobrescribe datos
   confirmados ni correcciones. Sin refinado que la blanquee.
5. Herramientas propias: propone una checklist solo con señal real
   (correcciones/👎/sin respuesta), se guarda solo si Eduardo aprueba su
   tarjeta, ejecución declarativa offline sin código ni permisos nuevos;
   macros igual, acciones sensibles siguen pidiendo confirmación.
6. Auto-evaluación: 👍/👎 reversible con registro y último ajuste visible;
   interruptor maestro «Auto-aprendizaje» (apagarlo apaga también el segundo
   plano; «recuerda que…» explícito sigue guardándose); tope de 200 recuerdos
   episódicos (nunca retira correcciones ni perfil); tope de 60 borradores.
7. Informe final en el chat: carencias, qué buscó, qué aprendió, propuestas
   y qué necesita aprobación. Seed v5 (71 fichas) con ficha del comando.

**Qué aprende de verdad**: conocimiento (fichas borrador con fuente),
memoria (correcciones/preferencias/hechos confirmados, visibles y borrables)
y herramientas/macros aprobadas; ajusta prioridades con tu feedback.
**Qué NO puede**: no reentrena pesos de un LLM en el teléfono, no reescribe
su propio código, no se da permisos nuevos ni actúa sin tu aprobación.
Lo controlas con el interruptor de auto-aprendizaje, las tarjetas de
confirmación y borrando fichas/recuerdos/herramientas en Cerebro.

## Límites / pendiente
- Compilar con JDK + Android SDK y probar en dispositivo: comando de
  evolución, tarjeta de búsqueda, burbuja, widget, voz, OCR, intents.
- Memoria episódica sin columnas de confianza/caducidad (sin migración):
  caducidad = decaimiento existente; correcciones no caducan a propósito.
- Tope de búsquedas por proceso: si Android mata la app, el contador reinicia.
- «Solo wifi» bloquea la búsqueda manual aunque des el sí en la tarjeta
  (respeta tu ajuste; el informe lo explica).
- PBKDF2 120k y cadena de auditoría sin HMAC: subirlos rompería respaldos/
  cadenas existentes; requieren versión nueva de formato.
- Instalaciones existentes con conectores sembrados como conectados antes:
  sigue pendiente el reset puntual anotado en CAMBIOS.md.
- fetchUrlContent de archivos permite http/hosts locales (posible SSRF si la
  URL viene de contenido externo); no bloqueado por si se usa en red local.

## Archivos modificados/nuevos (63, listos para subir)
Ver lista exacta en el informe de entrega; incluye CAMBIOS2.md y
SelfImprovementEngine.kt y ScopeAuditTest.kt nuevos.
