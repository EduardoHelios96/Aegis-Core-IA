package com.example.data.local

import com.example.data.model.KnowledgeCategory

internal object SeedKnowledgeLawTech {
    val articles: List<SeedArticleSpec> = listOf(
        // DERECHO Y NEGOCIOS (+8 -> total 11)
        SeedArticleSpec(
            title = "Principios Generales de Negociación (Método Harvard)",
            category = KnowledgeCategory.DERECHO,
            summary = "Estrategia para acuerdos duraderos basada en intereses, opciones y BATNA.",
            body = "1) Separa a las personas del problema. 2) Céntrate en intereses, no en posiciones rígidas. " +
                "3) Genera múltiples opciones de beneficio mutuo antes de decidir. 4) Usa criterios objetivos (precios de mercado, normas, precedentes). " +
                "Conoce siempre tu BATNA (mejor alternativa a un acuerdo negociado) antes de sentarte a negociar.",
            tags = listOf("negocios", "negociación", "harvard", "batna", "acuerdos"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Contratos NDA, SLA y Cláusulas Críticas",
            category = KnowledgeCategory.DERECHO,
            summary = "Qué revisar antes de firmar confidencialidad, niveles de servicio y responsabilidad.",
            body = "NDA (Confidencialidad): define qué es información confidencial, excepciones (dominio público), duración y jurisdicción. " +
                "SLA (Nivel de Servicio): especifica uptime (99.9% ≈ 43 min caída/mes), tiempos de respuesta y penalizaciones. " +
                "Revisa siempre limitación de responsabilidad, renovación automática, rescisión unilateral y propiedad de entregables.",
            tags = listOf("derecho", "nda", "sla", "contratos", "cláusulas"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Contabilidad Esencial: Balance, P&L y Flujo de Caja",
            category = KnowledgeCategory.DERECHO,
            summary = "Tres estados financieros clave para evaluar la salud real de un proyecto o empresa.",
            body = "Balance General: foto instantánea (Activo = Pasivo + Patrimonio). Estado de Resultados (P&L): ingresos menos costes en un periodo (margen bruto, EBITDA, beneficio neto). " +
                "Flujo de Caja (Cash Flow): entradas y salidas reales de efectivo; una empresa rentable en papel puede quebrar por falta de liquidez.",
            tags = listOf("negocios", "finanzas", "contabilidad", "flujo de caja", "ebitda"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Estructura Empresarial y Responsabilidad Limitada",
            category = KnowledgeCategory.DERECHO,
            summary = "Diferencias básicas entre autónomo, sociedad limitada (SL/LLC) y anónima (SA/Corp).",
            body = "Trabajador autónomo/sole proprietor: gestión simple pero responsabilidad patrimonial ilimitada. " +
                "SL / LLC: separa el patrimonio personal del empresarial y protege frente a deudas ordinarias de la sociedad. " +
                "SA / C-Corp: facilita entrada de inversores, emisión de acciones y pactos de socios (vesting, drag-along, tag-along).",
            tags = listOf("negocios", "derecho", "sociedades", "llc", "inversores"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Interés Compuesto, Inflación y Riesgo Financiero",
            category = KnowledgeCategory.DERECHO,
            summary = "Fórmula de capitalización, regla del 72 y erosión real del poder adquisitivo.",
            body = "Interés compuesto: VF = VP·(1 + r)ⁿ. Regla del 72: divide 72 entre la tasa anual (%) para estimar años necesarios en duplicar capital. " +
                "Tasa real ≈ tasa nominal − inflación. La diversificación entre clases de activos descorrelacionadas reduce riesgo específico sin sacrificar retorno esperado.",
            tags = listOf("finanzas", "interés compuesto", "inflación", "inversión", "riesgo"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Derechos Laborales y Contratación Remota",
            category = KnowledgeCategory.DERECHO,
            summary = "Aspectos legales clave al contratar o trabajar en remoto entre países.",
            body = "Distingue relación laboral (subordinación, horario fijo, herramientas del empleador) frente a prestación independiente (autonomía y facturación por entregables). " +
                "Al operar internacionalmente verifica residencia fiscal, convenios de doble imposición, seguridad social, cláusulas de propiedad intelectual y cumplimiento de privacidad local.",
            tags = listOf("derecho", "laboral", "remoto", "fiscalidad", "contratos"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Patentes, Marcas y Secretos Comerciales",
            category = KnowledgeCategory.DERECHO,
            summary = "Cuándo proteger una innovación por registro público o mediante secreto industrial.",
            body = "Patente: monopolio temporal (~20 años) para invenciones nuevas con actividad inventiva a cambio de publicarlas. " +
                "Marca: protege signos distintivos comerciales renovables indefinidamente. Secreto comercial (know-how, fórmulas): dura mientras se mantenga confidencial con medidas activas de acceso restringido.",
            tags = listOf("derecho", "patentes", "marcas", "propiedad intelectual", "secretos"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),
        SeedArticleSpec(
            title = "Métricas Clave de Producto: CAC, LTV y Churn",
            category = KnowledgeCategory.DERECHO,
            summary = "Indicadores unitarios para validar sostenibilidad comercial de software o servicios.",
            body = "CAC: coste de adquisición por cliente (marketing + ventas / nuevos clientes). LTV: valor de vida bruto esperado. " +
                "Regla saludable orientativa: relación LTV:CAC ≥ 3:1 y recuperación del CAC < 12 meses. Churn mensual mide porcentaje de clientes que cancelan; reducir churn impacta exponencialmente en crecimiento.",
            tags = listOf("negocios", "saas", "ltv", "cac", "churn"),
            sourceLabel = "Paquete Semilla · Derecho/Negocios v2.0"
        ),

        // TECNOLOGÍA E IA (+8 -> total 11)
        SeedArticleSpec(
            title = "Fundamentos de Redes: Modelo OSI, TCP/IP y DNS",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Cómo viajan los paquetes de datos desde una app hasta un servidor remoto.",
            body = "Modelo simplificado TCP/IP: Enlace (Ethernet/Wi-Fi), Internet (IPv4/IPv6), Transporte (TCP fiable con ACK y control de congestión; UDP rápido sin conexión) y Aplicación (HTTP/3 sobre QUIC, TLS, DNS). " +
                "DNS traduce dominios a direcciones IP. Un diagnóstico típico sigue: ping → DNS (nslookup/dig) → puerto/TLS (curl -v).",
            tags = listOf("redes", "tcpip", "dns", "http", "osi"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Ciberseguridad Móvil y Cifrado E2EE",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Prácticas de defensa esencial: AES-256, claves públicas, MFA y phishing.",
            body = "Cifrado simétrico (AES-256-GCM / ChaCha20) protege datos en reposo con rapidez; asimétrico (RSA/Ed25519/X25519) gestiona intercambio de claves y firmas. " +
                "Defensas básicas: gestor de contraseñas, MFA/passkeys (FIDO2), copias offline cifradas, verificación de dominios contra phishing y actualizaciones de seguridad del sistema.",
            tags = listOf("ciberseguridad", "cifrado", "aes256", "passkeys", "privacidad"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Linux y Termux: Comandos Esenciales",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Supervivencia en terminal Android/Linux: archivos, procesos, permisos y SSH.",
            body = "Navegación: ls -la, cd, pwd, find, grep -rn. Archivos: cp, mv, rm -i, tar -czf, unzip. " +
                "Permisos: chmod (r=4,w=2,x=1), chown. Procesos y red: ps aux, top/htop, df -h, free -m, curl -I, ssh usuario@host. " +
                "En Termux usa pkg update && pkg upgrade y termux-setup-storage para acceso seguro.",
            tags = listOf("linux", "termux", "terminal", "bash", "ssh"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Arquitectura de LLMs y Mecanismo de Atención",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Cómo funcionan los Transformers, tokens, ventana de contexto y temperatura.",
            body = "Un LLM divide el texto en subpalabras (tokens) y predice la distribución de probabilidad del siguiente token usando capas Transformer con autoatención (Q·Kᵀ/√dₖ → softmax·V). " +
                "Temperature baja (0–0.3) favorece precisión determinista; alta (0.8+) diversidad creativa. La ventana de contexto consume memoria cuadráticamente o vía KV-cache.",
            tags = listOf("ia", "llm", "transformers", "tokens", "atención"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Compresión de Datos: Deflate, Zstd, Brotli y Lossy",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Diferencias entre compresión sin pérdida para texto/JSON y con pérdida para media.",
            body = "Sin pérdida: Deflate/zlib (usado en ZIP, PNG y Aegis Core) combina LZ77 + Huffman; Zstd ofrece descompresión ultrarrápida y mejor ratio; Brotli destaca en web/texto. " +
                "Con pérdida: AVIF/WebP/JPEG para imagen y Opus/AAC para audio descartan información menos perceptible para el ojo u oído humano.",
            tags = listOf("compresión", "deflate", "zstd", "zlib", "almacenamiento"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Diseño de APIs REST, JSON y Webhooks",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Convenciones de métodos HTTP, códigos de estado, idempotencia y paginación.",
            body = "Métodos: GET (leer), POST (crear), PUT/PATCH (actualizar), DELETE (borrar). Códigos: 200 OK, 201 Created, 400 Bad Request, 401 Unauthorized, 403 Forbidden, 404 Not Found, 429 Too Many Requests, 500/503 Server Error. " +
                "Usa claves de idempotencia en pagos, límites de tasa (rate limiting) y firma HMAC en webhooks.",
            tags = listOf("apis", "rest", "json", "webhooks", "http"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Bases de Datos SQLite, Índices B-Tree y FTS5",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Por qué SQLite y Room logran búsquedas en milisegundos con cero servidor.",
            body = "SQLite almacena toda la base en un único archivo local ACID compatible con modo WAL (lecturas y escritura concurrentes). " +
                "Los índices B-Tree reducen búsquedas de O(n) a O(log n). FTS5 habilita búsqueda de texto completo con ranking BM25 ideal para enciclopedias y memorias de agentes offline.",
            tags = listOf("sqlite", "room", "fts5", "índices", "base de datos"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        ),
        SeedArticleSpec(
            title = "Git y Control de Versiones Eficiente",
            category = KnowledgeCategory.TECNOLOGIA,
            summary = "Flujo diario limpio con ramas, commits atómicos, rebase y recuperación segura.",
            body = "Comandos clave: git status, git add -p, git commit -m, git switch -c rama, git pull --rebase, git stash, git log --oneline --graph. " +
                "Evita subir claves API o binarios pesados (.gitignore). Si rompes una rama local, git reflog permite recuperar commits recientes durante semanas.",
            tags = listOf("git", "desarrollo", "ramas", "commits", "software"),
            sourceLabel = "Paquete Semilla · Tecnología v2.0"
        )
    )
}
