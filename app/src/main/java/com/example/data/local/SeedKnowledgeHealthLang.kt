package com.example.data.local

import com.example.data.model.KnowledgeCategory

internal object SeedKnowledgeHealthLang {
    val articles: List<SeedArticleSpec> = listOf(
        // SALUD Y PRIMEROS AUXILIOS (+8 -> total 11)
        SeedArticleSpec(
            title = "Atragantamiento y Maniobra de Heimlich",
            category = KnowledgeCategory.SALUD,
            summary = "Actuación segura ante obstrucción parcial o total de la vía aérea en adultos.",
            body = "Si la persona tose con fuerza, anímala a seguir tosiendo sin golpear la espalda. " +
                "Si no puede hablar, toser ni respirar: alterna 5 golpes interescapulares firmes con 5 compresiones abdominales hacia adentro y arriba por encima del ombligo. " +
                "Si pierde el conocimiento, inicia RCP y llama a emergencias (112/911). En embarazadas o lactantes se aplican variantes torácicas.",
            tags = listOf("salud", "atragantamiento", "heimlich", "primeros auxilios", "emergencia"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Quemaduras: Grados y Enfriamiento Seguro",
            category = KnowledgeCategory.SALUD,
            summary = "Clasificación básica y errores comunes a evitar ante quemaduras térmicas.",
            body = "Primer grado: enrojecimiento y dolor sin ampollas. Segundo grado: ampollas húmedas dolorosas. Tercer grado: piel pálida/carbonizada indolora (urgencia médica). " +
                "Enfría bajo agua corriente fresca (no helada) durante 15–20 min y cubre sin apretar con gasa estéril. Nunca uses hielo directo, mantequilla, pasta dental ni rompas ampollas.",
            tags = listOf("salud", "quemaduras", "primeros auxilios", "agua", "urgencias"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Fisiología del Ejercicio: Zona 2 y Fuerza",
            category = KnowledgeCategory.SALUD,
            summary = "Combinación óptima de cardio aeróbico, fuerza muscular y VO₂ máx.",
            body = "La OMS sugiere 150–300 min semanales de actividad aeróbica moderada (Zona 2: permite hablar frases cortas) más ≥2 días de entrenamiento de fuerza progresivo. " +
                "El cardio en Zona 2 mejora densidad mitocondrial y eficiencia metabólica; la fuerza preserva masa muscular, densidad ósea y sensibilidad a la insulina.",
            tags = listOf("salud", "ejercicio", "zona 2", "fuerza", "longevidad"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Nutrición Esencial: Macronutrientes y Fibra",
            category = KnowledgeCategory.SALUD,
            summary = "Función energética y estructural de proteínas, grasas, carbohidratos y fibra.",
            body = "Proteínas (~4 kcal/g): reparación tisular y enzimas. Carbohidratos (~4 kcal/g): energía rápida; prioriza integrales y legumbres. " +
                "Grasas (~9 kcal/g): hormonas, membranas y vitaminas liposolubles (A, D, E, K); prioriza insaturadas (aceite de oliva, frutos secos, pescado azul). " +
                "Fibra (25–35 g/día) nutre la microbiota y modula la glucemia.",
            tags = listOf("salud", "nutrición", "proteína", "fibra", "dieta"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Señales de Alarma de Ictus (Escala FAST)",
            category = KnowledgeCategory.SALUD,
            summary = "Identificación rápida de accidente cerebrovascular donde cada minuto cuenta.",
            body = "F (Face/Rostro): caída de un lado de la cara al sonreír. A (Arms/Brazos): debilidad o incapacidad para elevar ambos brazos por igual. " +
                "S (Speech/Habla): dificultad para articular palabras o frase incoherente. T (Time/Tiempo): llama de inmediato al 112/911 anotando la hora exacta de inicio de síntomas.",
            tags = listOf("salud", "ictus", "fast", "emergencia", "neurología"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Manejo del Estrés y Respiración Fisiológica",
            category = KnowledgeCategory.SALUD,
            summary = "Herramientas rápidas para regular el sistema nervioso autónomo sin equipo.",
            body = "El suspiro fisiológico (dos inhalaciones seguidas por la nariz + una exhalación larga por la boca) reduce rápidamente la activación simpática y la frecuencia cardiaca. " +
                "La respiración cuadrada (4-4-4-4) o exhalación prolongada (4 s inhala / 6–8 s exhala) activa el tono vagal y mejora el enfoque bajo presión.",
            tags = listOf("salud", "estrés", "respiración", "calma", "enfoque"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Ergonomía Visual y Regla 20-20-20",
            category = KnowledgeCategory.SALUD,
            summary = "Prevención de fatiga visual, dolor cervical y sobrecarga por pantallas móviles.",
            body = "Cada 20 minutos frente a pantalla, mira un punto a ~6 metros (20 pies) durante 20 segundos para relajar el músculo ciliar. " +
                "Eleva la pantalla cerca de la altura de los ojos para reducir carga cervical (cada 15° de flexión duplica tensión efectiva). Parpadea conscientemente para evitar ojo seco.",
            tags = listOf("salud", "ergonomía", "pantallas", "vista", "postura"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),
        SeedArticleSpec(
            title = "Golpe de Calor vs Agotamiento por Calor",
            category = KnowledgeCategory.SALUD,
            summary = "Diferencias críticas y enfriamiento inmediato en ambientes extremos.",
            body = "Agotamiento por calor: sudoración profusa, mareos, náuseas y pulso rápido; traslada a la sombra, afloja ropa y rehidrata. " +
                "Golpe de calor (emergencia vital): piel caliente, confusión o pérdida de conciencia, temperatura >40 °C. Enfría activamente (agua, paños en cuello/axilas/ingles) y llama a emergencias.",
            tags = listOf("salud", "calor", "emergencia", "hidratación", "verano"),
            sourceLabel = "Paquete Semilla · Salud v2.0"
        ),

        // IDIOMAS Y COMUNICACIÓN (+8 -> total 11)
        SeedArticleSpec(
            title = "Frases Clave de Supervivencia: Italiano (IT)",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Saludos, restaurante, transporte y ayuda básica en italiano.",
            body = "Hola / Buenos días: 'Ciao / Buongiorno'. Gracias / Por favor: 'Grazie / Per favore'. " +
                "¿Cuánto cuesta?: 'Quanto costa?'. La cuenta, por favor: 'Il conto, per favore'. " +
                "¿Dónde está la estación?: 'Dov'è la stazione?'. Necesito ayuda: 'Ho bisogno di aiuto'. " +
                "No entiendo: 'Non capisco'.",
            tags = listOf("idiomas", "italiano", "viaje", "frases", "comunicación"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Frases Clave y Fonética Básica: Ruso (RU)",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Expresiones esenciales transliteradas y guía de pronunciación cirílica.",
            body = "Hola (formal): 'Zdravstvuyte (Здравствуйте)'. Gracias: 'Spasibo (Спасибо)'. Por favor: 'Pozhaluysta (Пожалуйста)'. " +
                "Sí / No: 'Da / Nyet (Да / Нет)'. Ayuda: 'Pomogite (Помогите)'. ¿Dónde está el metro?: 'Gde metro? (Где метро?)'. " +
                "Letras engañosas: Р=R, Н=N, В=V, С=S, У=U.",
            tags = listOf("idiomas", "ruso", "cirílico", "fonética", "viaje"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Expresiones de Trabajo y Reuniones en Inglés",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Fórmulas profesionales para correos, presentaciones y negociación en inglés.",
            body = "Proponer agenda: 'Let's align on the next steps'. Pedir aclaración: 'Could you clarify what you mean by...?'. " +
                "Confirmar entrega: 'I'll follow up by Friday EOD'. Posponer educadamente: 'Let's revisit this in the next sprint'. " +
                "Cerrar correo: 'Best regards' / 'Looking forward to your feedback'.",
            tags = listOf("idiomas", "inglés", "negocios", "reuniones", "correo"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Comunicación No Violenta (CNV) en 4 Pasos",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Estructura clara para resolver conflictos sin atacar ni ponerse a la defensiva.",
            body = "1) Observación neutra (sin juicio): 'Cuando se pospuso la entrega dos veces...'. 2) Sentimiento real: '...me sentí preocupado'. " +
                "3) Necesidad subyacente: '...porque necesito previsibilidad para coordinar'. 4) Petición concreta y positiva: '¿Podemos fijar un hito de revisión el miércoles?'.",
            tags = listOf("comunicación", "cnv", "empatía", "conflictos", "liderazgo"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Principio de la Pirámide (Comunicación Ejecutiva)",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Estructura mensajes, informes y correos empezando siempre por la conclusión.",
            body = "Desarrollado por Barbara Minto: 1) Respuesta o recomendación principal primero. 2) 3 argumentos clave que la sostienen (MECE: mutuamente excluyentes, colectivamente exhaustivos). " +
                "3) Evidencia y datos detallados debajo. Ahorra tiempo al lector y evita enterrar lo importante al final.",
            tags = listOf("comunicación", "escritura", "ejecutiva", "mece", "informes"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Fonética Práctica del Inglés: Vocales Largas y TH",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Sonidos que más cambian significado entre hispanohablantes e inglés nativo.",
            body = "Contraste /ɪ/ vs /iː/: 'ship' (barco, corta) vs 'sheep' (oveja, larga). /ʊ/ vs /uː/: 'full' vs 'fool'. " +
                "Sonido TH sordo (/θ/ en 'think') y sonoro (/ð/ en 'this'): lengua suavemente entre dientes, nunca /t/ o /s/. " +
                "La vocal schwa (/ə/) aparece en sílabas átonas como 'about' o 'computer'.",
            tags = listOf("idiomas", "inglés", "fonética", "pronunciación", "habla"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Etiqueta Cultural y Negocios Internacionales",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Normas rápidas de cortesía en Japón, Europa y Latinoamérica.",
            body = "Japón: puntualidad estricta, reverencia leve, entregar tarjetas de visita con ambas manos y evitar el 'no' directo. " +
                "Alemania / Norte de Europa: comunicación directa, agenda estructurada y bajo contexto. " +
                "Latinoamérica / España: construcción de confianza personal previa al negocio, tono cálido y flexibilidad moderada.",
            tags = listOf("cultura", "etiqueta", "idiomas", "negocios", "protocolo"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        ),
        SeedArticleSpec(
            title = "Frases Útiles de Cortesía y Emergencia: Francés (FR)",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Expresiones cotidianas y pronunciación aproximada para viajar en países francófonos.",
            body = "Buenos días / Buenas noches: 'Bonjour / Bonsoir'. Por favor / Disculpe: 'S'il vous plaît / Excusez-moi'. " +
                "¿Habla español?: 'Parlez-vous espagnol?'. No comprendo: 'Je ne comprends pas'. " +
                "¿Cuánto es?: 'C'est combien?'. Ayuda: 'Au secours!' / 'J'ai besoin d'un médecin'.",
            tags = listOf("idiomas", "francés", "viaje", "emergencias", "frases"),
            sourceLabel = "Paquete Semilla · Idiomas v2.0"
        )
    )
}
