package com.example.domain.tools

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 100% safe recursive-descent mathematical & logical expression evaluator.
 * Strictly zero eval(), zero ScriptEngine, zero reflection, zero arbitrary code execution.
 *
 * Supported:
 *  - Arithmetic: +, -, *, /, %, ^ (exponentiation), parentheses, unary +/-
 *  - Comparisons: <, <=, >, >=, ==, != (returns 1.0 for true, 0.0 for false)
 *  - Allow-listed safe math functions:
 *    pow(a,b), sqrt(a), abs(a), round(a[,dec]), floor(a), ceil(a),
 *    min(a,b), max(a,b), clamp(x,lo,hi), if(cond,a,b), log(a), ln(a), exp(a)
 *  - Named numeric variables matching `[a-zA-Z_][a-zA-Z0-9_]*`
 */
object SafeFormulaEvaluator {
    private const val MAX_EXPR_LENGTH = 300
    private const val MAX_DEPTH = 24

    private val allowedFunctions = setOf(
        "pow", "sqrt", "abs", "round", "floor", "ceil",
        "min", "max", "clamp", "if", "log", "ln", "exp"
    )

    private val identifierRegex = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")

    sealed interface EvalResult {
        data class Ok(val value: Double) : EvalResult
        data class Err(val message: String) : EvalResult
    }

    fun evaluate(expression: String, variables: Map<String, Double>): EvalResult {
        val cleaned = expression
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .trim()
        if (cleaned.isEmpty()) return EvalResult.Err("La fórmula está vacía.")
        if (cleaned.length > MAX_EXPR_LENGTH) {
            return EvalResult.Err("La fórmula excede el máximo seguro de $MAX_EXPR_LENGTH caracteres.")
        }
        if (variables.size > 32) {
            return EvalResult.Err("Demasiadas variables (máximo 32).")
        }
        if (variables.values.any { !it.isFinite() }) {
            return EvalResult.Err("Algún valor no es un número finito válido.")
        }
        val lowerVars = variables.entries.associate { it.key.lowercase() to it.value }
        return try {
            val parser = Parser(cleaned, lowerVars)
            val result = parser.parseComparison(depth = 0)
            parser.skipSpaces()
            if (!parser.isAtEnd()) {
                return EvalResult.Err("Símbolo inesperado cerca de '${parser.peekChar()}'.")
            }
            if (result.isNaN() || result.isInfinite()) {
                return EvalResult.Err("El resultado matemático no es un número finito válido.")
            }
            EvalResult.Ok(result)
        } catch (e: SafeEvalException) {
            EvalResult.Err(e.message ?: "Error al evaluar fórmula segura.")
        } catch (e: IllegalArgumentException) {
            // p. ej. roundToLong() con valores fuera del rango de Long
            EvalResult.Err("El resultado está fuera del rango calculable.")
        }
    }

    fun validateSyntax(expression: String, declaredKeys: Set<String>): String? {
        val cleaned = expression.trim()
        if (cleaned.isEmpty()) return "La fórmula no puede estar vacía."
        if (cleaned.length > MAX_EXPR_LENGTH) return "La fórmula excede $MAX_EXPR_LENGTH caracteres."
        val sampleVars = declaredKeys.associateWith { key ->
            when {
                key.contains("tasa", true) || key.contains("rate", true) || key.contains("interes", true) -> 5.0
                key.contains("anio", true) || key.contains("año", true) || key.contains("time", true) || key.contains("n", true) -> 3.0
                else -> 10.0
            }
        }
        return when (val r = evaluate(cleaned, sampleVars)) {
            is EvalResult.Ok -> null
            is EvalResult.Err -> r.message
        }
    }

    fun isSafeIdentifier(key: String): Boolean = identifierRegex.matches(key)

    private class SafeEvalException(message: String) : RuntimeException(message)

    private class Parser(
        private val input: String,
        private val vars: Map<String, Double>
    ) {
        private var pos = 0

        // >0 al recorrer la rama muerta de un if(): se valida la sintaxis
        // pero no se evalúa (if(1, 10, 1/0) no debe fallar).
        private var suppressEval = 0

        fun isAtEnd(): Boolean = pos >= input.length
        fun peekChar(): Char = if (pos < input.length) input[pos] else '\u0000'

        fun skipSpaces() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun checkDepth(depth: Int) {
            if (depth > MAX_DEPTH) {
                throw SafeEvalException("Fórmula demasiado anidada (máximo $MAX_DEPTH niveles).")
            }
        }

        fun parseComparison(depth: Int): Double {
            checkDepth(depth)
            var left = parseAddSub(depth)
            skipSpaces()
            while (pos < input.length) {
                val op = when {
                    input.startsWith("<=", pos) -> { pos += 2; "<=" }
                    input.startsWith(">=", pos) -> { pos += 2; ">=" }
                    input.startsWith("==", pos) -> { pos += 2; "==" }
                    input.startsWith("!=", pos) -> { pos += 2; "!=" }
                    input[pos] == '<' -> { pos++; "<" }
                    input[pos] == '>' -> { pos++; ">" }
                    else -> break
                }
                val right = parseAddSub(depth)
                left = when (op) {
                    "<=" -> if (left <= right) 1.0 else 0.0
                    ">=" -> if (left >= right) 1.0 else 0.0
                    "==" -> if (abs(left - right) < 1e-9) 1.0 else 0.0
                    "!=" -> if (abs(left - right) >= 1e-9) 1.0 else 0.0
                    "<" -> if (left < right) 1.0 else 0.0
                    ">" -> if (left > right) 1.0 else 0.0
                    else -> left
                }
                skipSpaces()
            }
            return left
        }

        private fun parseAddSub(depth: Int): Double {
            checkDepth(depth)
            var value = parseMulDiv(depth)
            while (true) {
                skipSpaces()
                when (peekChar()) {
                    '+' -> { pos++; value += parseMulDiv(depth) }
                    '-' -> { pos++; value -= parseMulDiv(depth) }
                    else -> return value
                }
            }
        }

        private fun parseMulDiv(depth: Int): Double {
            checkDepth(depth)
            var value = parsePower(depth)
            while (true) {
                skipSpaces()
                when (peekChar()) {
                    '*' -> { pos++; value *= parsePower(depth) }
                    '/' -> {
                        pos++
                        val denom = parsePower(depth)
                        if (suppressEval == 0 && abs(denom) < 1e-12) throw SafeEvalException("División entre cero no permitida.")
                        if (suppressEval > 0) { value = 0.0; continue }
                        value /= denom
                    }
                    '%' -> {
                        pos++
                        val denom = parsePower(depth)
                        if (suppressEval == 0 && abs(denom) < 1e-12) throw SafeEvalException("Módulo entre cero no permitido.")
                        if (suppressEval > 0) { value = 0.0; continue }
                        value %= denom
                    }
                    else -> return value
                }
            }
        }

        private fun parsePower(depth: Int): Double {
            checkDepth(depth)
            val base = parseUnary(depth)
            skipSpaces()
            return if (peekChar() == '^') {
                pos++
                val exponent = parsePower(depth + 1) // Right-associative
                base.pow(exponent)
            } else {
                base
            }
        }

        private fun parseUnary(depth: Int): Double {
            checkDepth(depth)
            skipSpaces()
            return when (peekChar()) {
                '+' -> { pos++; parseUnary(depth + 1) }
                '-' -> { pos++; -parseUnary(depth + 1) }
                else -> parsePrimary(depth)
            }
        }

        private fun parsePrimary(depth: Int): Double {
            checkDepth(depth)
            skipSpaces()
            val c = peekChar()
            if (c == '(') {
                pos++
                val v = parseComparison(depth + 1)
                skipSpaces()
                if (peekChar() != ')') throw SafeEvalException("Falta paréntesis de cierre ')'.")
                pos++
                return v
            }
            if (c.isDigit() || c == '.') {
                return parseNumber()
            }
            if (c.isLetter() || c == '_') {
                val ident = parseIdentifier()
                skipSpaces()
                return if (peekChar() == '(') {
                    parseFunctionCall(ident.lowercase(), depth + 1)
                } else {
                    vars[ident.lowercase()]
                        ?: if (suppressEval > 0) 0.0
                        else throw SafeEvalException("Variable desconocida o no declarada: '$ident'.")
                }
            }
            throw SafeEvalException("Expresión inválida cerca de '$c'.")
        }

        private fun parseNumber(): Double {
            val start = pos
            var hasDot = false
            while (pos < input.length) {
                val ch = input[pos]
                if (ch.isDigit()) {
                    pos++
                } else if (ch == '.' && !hasDot) {
                    hasDot = true
                    pos++
                } else {
                    break
                }
            }
            val token = input.substring(start, pos)
            return token.toDoubleOrNull() ?: throw SafeEvalException("Número inválido: '$token'.")
        }

        private fun parseIdentifier(): String {
            val start = pos
            while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_')) {
                pos++
            }
            return input.substring(start, pos)
        }

        private fun parseFunctionCall(name: String, depth: Int): Double {
            if (name !in allowedFunctions) {
                throw SafeEvalException("Función no permitida por seguridad: '$name()'.")
            }
            pos++ // consume '('
            if (name == "if") return parseIfCall(depth)
            val args = mutableListOf<Double>()
            skipSpaces()
            if (peekChar() != ')') {
                while (true) {
                    args.add(parseComparison(depth + 1))
                    skipSpaces()
                    if (peekChar() == ',') {
                        pos++
                    } else {
                        break
                    }
                }
            }
            skipSpaces()
            if (peekChar() != ')') throw SafeEvalException("Falta ')' en llamada a $name().")
            pos++

            if (suppressEval > 0) return 0.0
            return when (name) {
                "pow" -> {
                    requireArgs(name, args, 2)
                    args[0].pow(args[1])
                }
                "sqrt" -> {
                    requireArgs(name, args, 1)
                    if (args[0] < 0.0) throw SafeEvalException("Raíz cuadrada de número negativo no válida.")
                    sqrt(args[0])
                }
                "abs" -> {
                    requireArgs(name, args, 1)
                    abs(args[0])
                }
                "floor" -> {
                    requireArgs(name, args, 1)
                    floor(args[0])
                }
                "ceil" -> {
                    requireArgs(name, args, 1)
                    ceil(args[0])
                }
                "round" -> {
                    if (args.size == 1) {
                        args[0].roundToLong().toDouble()
                    } else if (args.size == 2) {
                        if (args[1] !in 0.0..6.0 || args[1] % 1.0 != 0.0) throw SafeEvalException("round() admite de 0 a 6 decimales enteros.")
                        val factor = 10.0.pow(args[1].toInt())
                        (args[0] * factor).roundToLong().toDouble() / factor
                    } else {
                        throw SafeEvalException("round() requiere 1 o 2 argumentos.")
                    }
                }
                "min" -> {
                    if (args.isEmpty()) throw SafeEvalException("min() requiere al menos 1 argumento.")
                    args.reduce { a, b -> min(a, b) }
                }
                "max" -> {
                    if (args.isEmpty()) throw SafeEvalException("max() requiere al menos 1 argumento.")
                    args.reduce { a, b -> max(a, b) }
                }
                "clamp" -> {
                    requireArgs(name, args, 3)
                    args[0].coerceIn(min(args[1], args[2]), max(args[1], args[2]))
                }
                "if" -> {
                    requireArgs(name, args, 3)
                    if (abs(args[0]) > 1e-9) args[1] else args[2]
                }
                "log" -> {
                    requireArgs(name, args, 1)
                    if (args[0] <= 0.0) throw SafeEvalException("log() requiere valor positivo.")
                    log10(args[0])
                }
                "ln" -> {
                    requireArgs(name, args, 1)
                    if (args[0] <= 0.0) throw SafeEvalException("ln() requiere valor positivo.")
                    ln(args[0])
                }
                "exp" -> {
                    requireArgs(name, args, 1)
                    if (args[0] > 700.0) throw SafeEvalException("exp() desborda con ese valor.")
                    exp(args[0])
                }
                else -> throw SafeEvalException("Función no permitida: '$name'.")
            }
        }

        /** if(cond, a, b) perezoso: la rama no elegida solo se parsea. */
        private fun parseIfCall(depth: Int): Double {
            val cond = parseComparison(depth + 1)
            skipSpaces()
            if (peekChar() != ',') throw SafeEvalException("if() requiere exactamente 3 argumento(s).")
            pos++
            val takeFirst = abs(cond) > 1e-9
            val first = if (takeFirst) {
                parseComparison(depth + 1)
            } else {
                suppressEval++
                try { parseComparison(depth + 1) } finally { suppressEval-- }
            }
            skipSpaces()
            if (peekChar() != ',') throw SafeEvalException("if() requiere exactamente 3 argumento(s).")
            pos++
            val second = if (!takeFirst) {
                parseComparison(depth + 1)
            } else {
                suppressEval++
                try { parseComparison(depth + 1) } finally { suppressEval-- }
            }
            skipSpaces()
            if (peekChar() != ')') throw SafeEvalException("Falta ')' en llamada a if().")
            pos++
            return if (takeFirst) first else second
        }

        private fun requireArgs(name: String, args: List<Double>, count: Int) {
            if (args.size != count) {
                throw SafeEvalException("$name() requiere exactamente $count argumento(s).")
            }
        }
    }
}
