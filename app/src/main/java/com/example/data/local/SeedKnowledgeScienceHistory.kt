package com.example.data.local

import com.example.data.model.KnowledgeCategory

internal object SeedKnowledgeScienceHistory {
    val articles: List<SeedArticleSpec> = listOf(
        // CIENCIA Y FÍSICA (+8 -> total 11)
        SeedArticleSpec(
            title = "Electromagnetismo y Ecuaciones de Maxwell",
            category = KnowledgeCategory.CIENCIA,
            summary = "Unificación de electricidad, magnetismo y propagación de la luz en cuatro ecuaciones.",
            body = "1) Ley de Gauss eléctrica: las cargas generan campo eléctrico. 2) Gauss magnética: no existen monopolos magnéticos aislados. " +
                "3) Ley de Faraday: un campo magnético variable induce un campo eléctrico (base de generadores y transformadores). " +
                "4) Ampère-Maxwell: corrientes y campos eléctricos variables generan campo magnético. Predicen ondas electromagnéticas a velocidad c ≈ 299.792 km/s.",
            tags = listOf("física", "maxwell", "electricidad", "magnetismo", "luz"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Mecánica Cuántica Esencial: Dualidad y Superposición",
            category = KnowledgeCategory.CIENCIA,
            summary = "Principios básicos del mundo subatómico: cuantización, incertidumbre y entrelazamiento.",
            body = "A escala atómica la energía se intercambia en cuantos (E = h·f). Partículas como electrones exhiben dualidad onda-partícula (λ = h/p). " +
                "El principio de incertidumbre de Heisenberg limita conocer con precisión simultánea posición y momento (Δx·Δp ≥ ħ/2). " +
                "La superposición y el entrelazamiento sustentan la computación cuántica (qubits), criptografía cuántica y resonancia magnética.",
            tags = listOf("física", "cuántica", "heisenberg", "qubits", "átomo"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Relatividad Especial y Dilatación Temporal",
            category = KnowledgeCategory.CIENCIA,
            summary = "Cómo velocidad cercana a la luz y gravedad afectan tiempo, espacio y masa-energía.",
            body = "Postulada por Einstein en 1905: las leyes físicas son iguales en marcos inerciales y la velocidad de la luz en el vacío es constante. " +
                "Consecuencias: dilatación del tiempo, contracción de longitud y equivalencia masa-energía (E = mc²). " +
                "Aplicación diaria: los satélites GPS corrigen ~38 microsegundos diarios combinando relatividad especial y general para mantener precisión métrica.",
            tags = listOf("física", "einstein", "relatividad", "gps", "tiempo"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "ADN, ARN y Síntesis Proteica",
            category = KnowledgeCategory.CIENCIA,
            summary = "Dogma central de la biología molecular desde la doble hélice hasta las proteínas.",
            body = "El ADN almacena información genética en pares de bases A-T y C-G. Durante la transcripción se copia a ARN mensajero (ARNm, donde T se sustituye por U). " +
                "En la traducción, los ribosomas leen codones de 3 nucleótidos para ensamblar aminoácidos en proteínas funcionales. " +
                "CRISPR-Cas9 permite editar secuencias específicas de ADN con alta precisión en investigación biomédica.",
            tags = listOf("biología", "adn", "arn", "genética", "crispr"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Neurociencia Básica: Sinapsis y Neuroplasticidad",
            category = KnowledgeCategory.CIENCIA,
            summary = "Transmisión eléctrica-química en neuronas y capacidad de reorganización cerebral.",
            body = "Las neuronas transmiten impulsos mediante potenciales de acción (flujo de Na⁺/K⁺) y liberan neurotransmisores en la sinapsis: glutamato (excitatorio), GABA (inhibitorio), dopamina (motivación/recompensa), serotonina (estado de ánimo). " +
                "La potenciación a largo plazo refuerza conexiones repetidas: base biológica de la memoria, aprendizaje de habilidades y rehabilitación neurológica.",
            tags = listOf("neurociencia", "cerebro", "sinapsis", "dopamina", "plasticidad"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Tabla Periódica y Enlaces Químicos",
            category = KnowledgeCategory.CIENCIA,
            summary = "Tendencias periódicas y diferencias entre enlace iónico, covalente y metálico.",
            body = "Los elementos se ordenan por número atómico (protones) y comparten propiedades por grupo (electrones de valencia). " +
                "Enlace iónico: transferencia de electrones (ej. NaCl). Covalente: compartición de pares de electrones (ej. H₂O, CO₂). " +
                "Metálico: mar de electrones deslocalizados que explica conductividad térmica y eléctrica. Electronegatividad crece hacia arriba y derecha.",
            tags = listOf("química", "átomos", "enlaces", "elementos", "moléculas"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Astronomía Básica: Ciclo Estelar y Agujeros Negros",
            category = KnowledgeCategory.CIENCIA,
            summary = "Nacimiento, fusión nuclear y evolución final de estrellas según su masa.",
            body = "Las estrellas nacen del colapso gravitatorio de nebulosas e inician fusión de hidrógeno a helio. " +
                "Estrellas tipo Sol terminan como enanas blancas; estrellas muy masivas colapsan en supernovas dejando estrellas de neutrones o agujeros negros cuyo horizonte de sucesos impide escapar incluso a la luz. " +
                "El año luz (~9.46×10¹² km) mide distancia, no tiempo.",
            tags = listOf("astronomía", "estrellas", "agujeros negros", "espacio", "supernova"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),
        SeedArticleSpec(
            title = "Fotosíntesis y Ciclo Global del Carbono",
            category = KnowledgeCategory.CIENCIA,
            summary = "Conversión de luz solar, CO₂ y agua en glucosa y oxígeno por cloroplastos.",
            body = "Fase luminosa (tilacoides): absorbe fotones, divide H₂O liberando O₂ y genera ATP y NADPH. " +
                "Fase oscura / ciclo de Calvin (estroma): fija CO₂ en carbohidratos (6CO₂ + 6H₂O + luz → C₆H₁₂O₆ + 6O₂). " +
                "Es el motor primario de las cadenas tróficas terrestres y oceánicas y regula el equilibrio atmosférico de carbono.",
            tags = listOf("biología", "fotosíntesis", "carbono", "ecología", "plantas"),
            sourceLabel = "Paquete Semilla · Ciencia v2.0"
        ),

        // HISTORIA Y CULTURA (+8 -> total 11)
        SeedArticleSpec(
            title = "Antigua Grecia: Democracia, Filosofía y Método",
            category = KnowledgeCategory.HISTORIA,
            summary = "Bases cívicas, éticas y racionales nacidas en las polis griegas.",
            body = "Atenas desarrolló la democracia directa para ciudadanos varones adultos mediante la Asamblea (Ekklesía). " +
                "Sócrates impulsó la mayéutica; Platón la academia y la teoría de ideas; Aristóteles la lógica formal, ética de la virtud y clasificación empírica. " +
                "Euclides y Arquímedes sentaron fundamentos de geometría deductiva e hidrostática.",
            tags = listOf("historia", "grecia", "filosofía", "democracia", "aristóteles"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Imperio Romano: Derecho, Ingeniería y Caída",
            category = KnowledgeCategory.HISTORIA,
            summary = "Legado institucional romano en leyes civiles, acueductos, calzadas y lengua.",
            body = "Roma consolidó un sistema legal codificado (Corpus Juris Civilis) base del derecho continental moderno, redes de calzadas y hormigón puzolánico en obras como el Panteón y acueductos. " +
                "En 476 d. C. cayó el Imperio de Occidente por presión migratoria, crisis económica e inestabilidad política; Oriente (Bizancio) perduró hasta 1453.",
            tags = listOf("historia", "roma", "derecho romano", "ingeniería", "bizancio"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Edad de Oro Islámica y Preservación Científica",
            category = KnowledgeCategory.HISTORIA,
            summary = "Contribuciones clave en álgebra, óptica, astronomía y medicina entre los siglos VIII y XIII.",
            body = "Centros como la Casa de la Sabiduría en Bagdad tradujeron obras griegas, persas e indias. " +
                "Al-Juarismi dio nombre al álgebra y al algoritmo; Alhacén sentó bases del método experimental en óptica; Avicena sistematizó la medicina en el Canon. " +
                "La numeración indoarábiga y el cero llegaron a Europa por esta ruta.",
            tags = listOf("historia", "ciencia", "álgebra", "islámica", "bagdad"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Renacimiento y Revolución Científica (XVI–XVII)",
            category = KnowledgeCategory.HISTORIA,
            summary = "Paso de la autoridad dogmática a la observación, experimentación y cálculo matemático.",
            body = "Copérnico propuso el heliocentrismo, Kepler describió órbitas elípticas y Galileo combinó telescopio con experimentación cuantitativa. " +
                "Francis Bacon formalizó el método inductivo y Descartes el racionalismo analítico. Culminó con la síntesis de gravitación universal y cálculo infinitesimal de Newton y Leibniz.",
            tags = listOf("historia", "renacimiento", "galileo", "copérnico", "ciencia"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Ilustración, Revolución Francesa y Derechos Humanos",
            category = KnowledgeCategory.HISTORIA,
            summary = "Separación de poderes, soberanía popular y codificación de derechos ciudadanos.",
            body = "Pensadores como Montesquieu (división de poderes), Voltaire (libertad de expresión) y Rousseau (contrato social) influyeron en la independencia de EE. UU. (1776) y la Revolución Francesa (1789). " +
                "La Declaración de los Derechos del Hombre y del Ciudadano estableció igualdad ante la ley y presunción de inocencia.",
            tags = listOf("historia", "ilustración", "francia", "derechos humanos", "política"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Guerras Mundiales y Orden Internacional (1914–1945)",
            category = KnowledgeCategory.HISTORIA,
            summary = "Causas estructurales, hitos geopolíticos y nacimiento de la ONU y Bretton Woods.",
            body = "La Primera Guerra Mundial (1914–1918) derribó imperios europeos y desembocó en el Tratado de Versalles. " +
                "La crisis de 1929 y el auge de totalitarismos llevaron a la Segunda Guerra Mundial (1939–1945). " +
                "En la posguerra nacieron la ONU (1945), la Declaración Universal de Derechos Humanos (1948), el FMI y el Banco Mundial.",
            tags = listOf("historia", "geopolítica", "onu", "siglo xx", "guerra mundial"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Guerra Fría y Geopolítica Contemporánea",
            category = KnowledgeCategory.HISTORIA,
            summary = "Bipolaridad EE. UU.–URSS, carrera espacial, descolonización y mundo multipolar.",
            body = "Entre 1947 y 1991 EE. UU. y la URSS compitieron por influencia tecnológica, militar e ideológica sin choque nuclear directo (disuasión MAD). " +
                "Impulsó satélites, la llegada a la Luna (1969) y microelectrónica. Tras la caída del Muro de Berlín (1989) surgió una globalización hoy en transición hacia cadenas de suministro regionales y multipolaridad.",
            tags = listOf("historia", "geopolítica", "guerra fría", "espacio", "globalización"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        ),
        SeedArticleSpec(
            title = "Mitología Comparada: Arquetipos Universales",
            category = KnowledgeCategory.HISTORIA,
            summary = "Patrones narrativos comunes en mitos griegos, nórdicos, mesoamericanos y orientales.",
            body = "Diversas culturas comparten motivos simbólicos: diluvios renovadores, árboles cósmicos (Yggdrasil, ceiba maya), robo del fuego (Prometeo) y el viaje del héroe (llamada, prueba, retorno). " +
                "Panteones clave: Olimpo griego (Zeus, Atenea, Apolo), Asgard nórdico (Odín, Thor, Freyja) y tradición mexica (Quetzalcóatl, Tezcatlipoca).",
            tags = listOf("cultura", "mitología", "grecia", "nórdica", "arquetipos"),
            sourceLabel = "Paquete Semilla · Historia v2.0"
        )
    )
}
