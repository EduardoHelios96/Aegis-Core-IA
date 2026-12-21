package com.example.data.local

import com.example.data.model.KnowledgeCategory

data class SeedArticleSpec(
    val title: String,
    val category: KnowledgeCategory,
    val summary: String,
    val body: String,
    val tags: List<String>,
    val sourceLabel: String
)

object SeedKnowledge {
    private val coreArticles: List<SeedArticleSpec> = listOf(
        // CIENCIA
        SeedArticleSpec(
            title = "Leyes del Movimiento de Newton",
            category = KnowledgeCategory.CIENCIA,
            summary = "Los tres principios fundamentales que describen la dinámica clásica de los cuerpos bajo fuerzas.",
            body = "1) Ley de Inercia: un cuerpo permanece en reposo o movimiento rectilíneo uniforme si la fuerza neta es cero. " +
                "2) Ley Fundamental de la Dinámica: la aceleración es proporcional a la fuerza neta e inversamente proporcional a la masa (F = m · a). " +
                "3) Principio de Acción y Reacción: toda fuerza ejercida por un cuerpo sobre otro genera una fuerza igual y en sentido contrario. " +
                "Aplicaciones prácticas: cálculo orbital básico, seguridad vehicular (cinturones e impactos) y mecánica estructural.",
            tags = listOf("física", "mecánica", "newton", "fuerza", "dinámica"),
            sourceLabel = "Paquete Semilla · Ciencia v1.0"
        ),
        SeedArticleSpec(
            title = "Estructura Celular y Síntesis de ATP",
            category = KnowledgeCategory.CIENCIA,
            summary = "Cómo las mitocondrias convierten glucosa y oxígeno en energía química utilizable (ATP).",
            body = "La respiración celular consta de glucólisis (en el citosol), ciclo de Krebs (matriz mitocondrial) y cadena de transporte de electrones (membrana interna). " +
                "A partir de una molécula de glucosa se producen aproximadamente 30 a 32 moléculas de ATP en condiciones aeróbicas. " +
                "En ausencia de oxígeno, la célula recurre a la fermentación láctica o alcohólica, obteniendo solo 2 ATP netos.",
            tags = listOf("biología", "célula", "atp", "mitocondria", "energía"),
            sourceLabel = "Paquete Semilla · Ciencia v1.0"
        ),
        SeedArticleSpec(
            title = "Termodinámica y Entropía",
            category = KnowledgeCategory.CIENCIA,
            summary = "Conservación de la energía, irreversibilidad de procesos y eficiencia térmica.",
            body = "La primera ley establece que la energía no se crea ni se destruye, solo se transforma (ΔU = Q - W). " +
                "La segunda ley indica que en todo sistema aislado la entropía tiende a aumentar, imponiendo un límite máximo a la eficiencia de motores térmicos (ciclo de Carnot: η = 1 - Tc/Th). " +
                "La tercera ley postula que al aproximarse al cero absoluto (0 K), la entropía de un cristal perfecto tiende a cero.",
            tags = listOf("física", "entropía", "energía", "termodinámica", "calor"),
            sourceLabel = "Paquete Semilla · Ciencia v1.0"
        ),
        // HISTORIA
        SeedArticleSpec(
            title = "La Imprenta de Gutenberg (c. 1440)",
            category = KnowledgeCategory.HISTORIA,
            summary = "Revolución en la difusión del conocimiento mediante tipos móviles metálicos.",
            body = "Johannes Gutenberg combinó tipos móviles de aleación plomo-estaño-antimonio, tinta oleosa y una prensa mecánica inspirada en las prensas de vino. " +
                "Esto redujo drásticamente el coste de copiar libros, impulsando el Renacimiento, la Reforma Protestante, la estandarización de idiomas vernáculos y el surgimiento de la ciencia moderna basada en revisión por pares impresa.",
            tags = listOf("historia", "gutenberg", "imprenta", "renacimiento", "libros"),
            sourceLabel = "Paquete Semilla · Historia v1.0"
        ),
        SeedArticleSpec(
            title = "Revolución Industrial y Máquina de Vapor",
            category = KnowledgeCategory.HISTORIA,
            summary = "Transición de economías agrarias a producción mecanizada entre los siglos XVIII y XIX.",
            body = "Iniciada en Gran Bretaña hacia 1760, la Primera Revolución Industrial se apoyó en el carbón, la siderurgia y la máquina de vapor mejorada por James Watt. " +
                "Generó ferrocarriles, fábricas textiles, urbanización acelerada y nuevas formas de organización laboral. La Segunda Revolución Industrial sumó electricidad, petróleo, química orgánica y telecomunicaciones.",
            tags = listOf("historia", "industria", "watt", "vapor", "economía"),
            sourceLabel = "Paquete Semilla · Historia v1.0"
        ),
        SeedArticleSpec(
            title = "Historia de Internet: De ARPANET a la Web",
            category = KnowledgeCategory.HISTORIA,
            summary = "Evolución de la conmutación de paquetes, TCP/IP y el protocolo HTTP.",
            body = "ARPANET conectó los primeros nodos universitarios en 1969 utilizando conmutación de paquetes resiliente. " +
                "En 1983 adoptó el conjunto de protocolos TCP/IP desarrollado por Vint Cerf y Bob Kahn, unificando redes heterogéneas. " +
                "En 1989–1991, Tim Berners-Lee publicó HTML, URI y HTTP en el CERN, haciendo accesible la red global mediante hipertexto y navegadores.",
            tags = listOf("historia", "internet", "tcpip", "arpanet", "web"),
            sourceLabel = "Paquete Semilla · Historia v1.0"
        ),
        // DERECHO
        SeedArticleSpec(
            title = "Principios del RGPD y Privacidad por Diseño",
            category = KnowledgeCategory.DERECHO,
            summary = "Reglas clave de protección de datos personales: minimización, consentimiento y derechos ARCO+.",
            body = "El Reglamento General de Protección de Datos exige licitud, lealtad, transparencia, limitación de la finalidad y minimización de datos. " +
                "La privacidad por diseño y por defecto implica cifrado local, retención mínima y control granular del usuario. " +
                "Incluye derechos de acceso, rectificación, supresión (olvido), portabilidad y oposición. Las arquitecturas Offline-First reducen la superficie de exposición al mantener los datos en el dispositivo.",
            tags = listOf("derecho", "rgpd", "privacidad", "datos", "seguridad"),
            sourceLabel = "Paquete Semilla · Derecho v1.0"
        ),
        SeedArticleSpec(
            title = "Propiedad Intelectual y Licencias Abiertas",
            category = KnowledgeCategory.DERECHO,
            summary = "Diferencias prácticas entre licencias MIT, Apache 2.0, GPL y Creative Commons.",
            body = "Las licencias permisivas (MIT, BSD, Apache 2.0) permiten uso comercial, modificación y distribución manteniendo el aviso de copyright; Apache 2.0 añade concesión explícita de patentes. " +
                "Las licencias copyleft (GPLv3) exigen que las obras derivadas distribuidas conserven la misma licencia abierta. " +
                "Creative Commons (CC BY, CC BY-SA) regula contenido textual, enciclopédico y multimedia.",
            tags = listOf("derecho", "licencias", "mit", "gpl", "creative commons"),
            sourceLabel = "Paquete Semilla · Derecho v1.0"
        ),
        SeedArticleSpec(
            title = "Validez de Contratos y Firma Electrónica",
            category = KnowledgeCategory.DERECHO,
            summary = "Elementos esenciales de un contrato válido y niveles de firma digital.",
            body = "Todo contrato requiere consentimiento libre, objeto lícito y causa válida. " +
                "En entornos digitales se distinguen firma electrónica simple, avanzada (vinculada de forma única al firmante mediante criptografía asimétrica) y cualificada (respaldada por certificado emitido por prestador acreditado). " +
                "El sello de tiempo y el hash SHA-256 prueban la integridad documental.",
            tags = listOf("derecho", "contratos", "firma", "digital", "sha256"),
            sourceLabel = "Paquete Semilla · Derecho v1.0"
        ),
        // TECNOLOGIA
        SeedArticleSpec(
            title = "RAG Local y Búsqueda Léxica BM25",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Cómo recuperar conocimiento offline con latencia mínima combinando índices locales y compresión.",
            body = "En dispositivos móviles con RAM limitada, la recuperación aumentada (RAG) offline puede operar mediante índices invertidos en SQLite y puntuación BM25 (frecuencia de término saturada e IDF). " +
                "Combinar resúmenes comprimidos con Deflate/Zstd y embeddings cuantizados (int8) permite almacenar decenas de miles de artículos enciclopédicos ocupando pocos megabytes con respuesta inferior a 20 ms.",
            tags = listOf("tecnología", "rag", "bm25", "offline", "ia"),
            sourceLabel = "Paquete Semilla · Tecnología v1.0"
        ),
        SeedArticleSpec(
            title = "Defensa contra Prompt Injection",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Patrones de mitigación para agentes con herramientas y acceso a fuentes externas.",
            body = "La inyección de prompts ocurre cuando datos no confiables (correos, páginas web o mensajes) intentan sobrescribir las instrucciones del sistema o forzar acciones no autorizadas. " +
                "Las defensas esenciales incluyen: 1) separación estricta entre instrucciones y datos; 2) filtrado y neutralización de patrones maliciosos; 3) enmascaramiento de PII; 4) principio de menor privilegio en conectores; y 5) confirmación Human-in-the-Loop obligatoria para operaciones de escritura.",
            tags = listOf("tecnología", "seguridad", "prompt injection", "agentes", "guardrails"),
            sourceLabel = "Paquete Semilla · Tecnología v1.0"
        ),
        SeedArticleSpec(
            title = "Inferencia Edge AI y Cuantización INT4/INT8",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Ejecución eficiente de modelos ligeros en NPUs y GPUs móviles de gama alta.",
            body = "Un smartphone moderno (ej. Snapdragon 8 Gen 3 con 16 GB de RAM) puede ejecutar modelos de lenguaje ligeros cuantizados a 4 bits (INT4/AWQ/GGUF) acelerados por NPU o Vulkan/OpenCL. " +
                "Un modelo de 3B a 4B parámetros en INT4 requiere ~2.2 a 3 GB de RAM, dejando margen cómodo para el sistema operativo, contexto KV-cache y la base RAG local comprimida.",
            tags = listOf("tecnología", "edge ai", "cuantización", "android", "npu"),
            sourceLabel = "Paquete Semilla · Tecnología v1.0"
        ),
        // SALUD BÁSICA
        SeedArticleSpec(
            title = "Primeros Auxilios: Protocolo PAS",
            category = KnowledgeCategory.SALUD,
            summary = "Pasos inmediatos ante una emergencia: Proteger, Avisar y Socorrer de forma segura.",
            body = "1) Proteger: asegura la zona para evitar riesgos secundarios para ti y la víctima. " +
                "2) Avisar: contacta servicios de emergencia (112/911) indicando ubicación exacta, estado consciente/respiración y número de afectados. " +
                "3) Socorrer: si no respira con normalidad, inicia compresiones torácicas (100–120/min). Ante hemorragia externa, aplica presión directa con gasa limpia. Nota: información educativa; acude siempre a profesionales médicos.",
            tags = listOf("salud", "primeros auxilios", "pas", "emergencia", "rcp"),
            sourceLabel = "Paquete Semilla · Salud v1.0"
        ),
        SeedArticleSpec(
            title = "Hidratación y Signos de Deshidratación",
            category = KnowledgeCategory.SALUD,
            summary = "Reconocimiento rápido de déficit hídrico y rehidratación oral segura.",
            body = "Los signos tempranos incluyen sed intensa, boca seca, fatiga, mareos y orina oscura de bajo volumen. " +
                "La rehidratación oral con agua y electrolitos equilibrados (sodio y glucosa en baja proporción) es eficaz en casos leves. " +
                "Confusión, fiebre alta, incapacidad para retener líquidos o taquicardia requieren atención médica urgente.",
            tags = listOf("salud", "hidratación", "electrolitos", "agua", "prevención"),
            sourceLabel = "Paquete Semilla · Salud v1.0"
        ),
        SeedArticleSpec(
            title = "Higiene del Sueño y Ritmo Circadiano",
            category = KnowledgeCategory.SALUD,
            summary = "Hábitos basados en evidencia para optimizar memoria, atención y recuperación nocturna.",
            body = "Mantener horarios regulares de sueño y exposición a luz natural matutina sincroniza el núcleo supraquiasmático. " +
                "Se recomienda reducir luz azul brillante 60 minutos antes de dormir, mantener la habitación fresca (18–20 °C), evitar cafeína 6–8 horas antes del descanso y reservar la cama para el sueño. La mayoría de adultos requiere entre 7 y 9 horas.",
            tags = listOf("salud", "sueño", "descanso", "circadiano", "memoria"),
            sourceLabel = "Paquete Semilla · Salud v1.0"
        ),
        // IDIOMAS
        SeedArticleSpec(
            title = "Frases Esenciales de Viaje: Inglés / Francés / Japonés",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Referencia rápida offline de cortesía, orientación y emergencias en tres idiomas.",
            body = "Saludo: EN 'Hello' · FR 'Bonjour' · JP 'Konnichiwa (こんにちは)'. " +
                "Gracias: EN 'Thank you' · FR 'Merci' · JP 'Arigatou gozaimasu (ありがとうございます)'. " +
                "Necesito ayuda: EN 'I need help' · FR 'J’ai besoin d’aide' · JP 'Tasukete kudasai (助けてください)'. " +
                "¿Dónde está la estación?: EN 'Where is the station?' · FR 'Où est la gare?' · JP 'Eki wa doko desu ka?'.",
            tags = listOf("idiomas", "inglés", "francés", "japonés", "viaje"),
            sourceLabel = "Paquete Semilla · Idiomas v1.0"
        ),
        SeedArticleSpec(
            title = "Falsos Amigos Frecuentes Español–Inglés",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Palabras similares en forma pero distintas en significado para evitar errores de traducción.",
            body = "Actually = en realidad (no 'actualmente', que es 'currently'). " +
                "Assist = ayudar (no 'asistir', que es 'attend'). " +
                "Library = biblioteca (no 'librería', que es 'bookstore'). " +
                "Sensible = sensato (no 'sensible', que es 'sensitive'). " +
                "Resume = reanudar / currículum (no 'resumir', que es 'summarize').",
            tags = listOf("idiomas", "inglés", "español", "traducción", "vocabulario"),
            sourceLabel = "Paquete Semilla · Idiomas v1.0"
        ),
        SeedArticleSpec(
            title = "Repetición Espaciada (Método SRS / Leitner)",
            category = KnowledgeCategory.IDIOMAS,
            summary = "Técnica óptima para memorizar vocabulario y conceptos offline a largo plazo.",
            body = "La repetición espaciada programa cada repaso justo antes de que ocurra el olvido (curva de Ebbinghaus). " +
                "En el sistema Leitner, los conceptos dominados avanzan a cajas de revisión cada vez más espaciadas (1, 3, 7, 14 y 30 días), mientras que los fallados regresan a la caja 1. " +
                "Maximiza la retención con sesiones breves de 10–15 minutos diarios.",
            tags = listOf("idiomas", "memoria", "srs", "estudio", "leitner"),
            sourceLabel = "Paquete Semilla · Idiomas v1.0"
        )
    )

    val articles: List<SeedArticleSpec> = coreArticles +
        SeedKnowledgeScienceHistory.articles +
        SeedKnowledgeLawTech.articles +
        SeedKnowledgeHealthLang.articles
}
