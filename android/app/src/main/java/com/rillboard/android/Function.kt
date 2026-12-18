package com.rillboard.android

import kotlin.math.*

typealias Curve = (Double) -> Double

// Parse only the supported arithmetic grammar. Powers associate to the right.
class FunctionParser(expression: String) {
    private val input = expression.lowercase().replace("−","-").replace("×","*")
        .replace("÷","/").replace("²","^2").replace("³","^3").replace("π","pi")
        .replace(Regex("^\\s*(y|f\\(x\\))\\s*=\\s*"),"")
    private var pos = 0
    private fun peek(): Char {
        while (pos<input.length && input[pos].isWhitespace()) pos++
        return input.getOrNull(pos) ?: '\u0000'
    }
    private fun take(c: Char): Boolean {
        if (peek()!=c) return false
        pos++
        return true
    }
    fun parse(): Curve {
        require(input.length<=120) { "Use up to 120 characters per function." }
        val result = expression(0)
        peek()
        require(pos==input.length) { "Unexpected symbol at position ${pos+1}." }
        return result
    }
    private fun expression(priority: Int): Curve {
        var value = atom()
        while (true) {
            val op = peek()
            val level = when (op) {
                '+','-' -> 1
                '*','/' -> 2
                '^' -> 4
                in 'a'..'z','(' -> 2
                else -> break
            }
            if (level < priority) break
            if (op in "+-*/^") pos++
            val left = value
            val right = expression(if (op=='^') level else level+1)
            value = { x -> when (op) {
                '+' -> left(x)+right(x)
                '-' -> left(x)-right(x)
                '/' -> left(x)/right(x)
                '^' -> left(x).pow(right(x))
                else -> left(x)*right(x)
            } }
        }
        return value
    }
    private fun atom(): Curve {
        if (take('-')) {
            val arg = expression(3)
            return { -arg(it) }
        }
        if (take('+')) return expression(3)
        if (take('(')) return bracket()
        val start = pos
        if (peek().isDigit() || peek()=='.') {
            while (pos<input.length && (input[pos].isDigit() || input[pos]=='.')) pos++
            val n = input.substring(start,pos).toDoubleOrNull()
                ?: throw IllegalArgumentException("Check the decimal point.")
            return { n }
        }
        if (take('x')) return { it }
        while (pos<input.length && input[pos] in 'a'..'z') pos++
        val name = input.substring(start,pos)
        if (name=="pi") return { PI }
        if (name=="e") return { E }
        val fn: Curve = when (name) {
            "sin" -> ::sin
            "cos" -> ::cos
            "tan" -> ::tan
            "asin" -> ::asin
            "acos" -> ::acos
            "atan" -> ::atan
            "sqrt" -> ::sqrt
            "abs" -> ::abs
            "exp" -> ::exp
            "ln" -> ::ln
            "log" -> ::log10
            "floor" -> ::floor
            "ceil" -> ::ceil
            "" -> throw IllegalArgumentException("Expected x or a number at position ${pos+1}.")
            else -> throw IllegalArgumentException("Unknown function “$name”.")
        }
        require(take('(')) { "Use parentheses, like $name(x)." }
        val arg = bracket()
        return { fn(arg(it)) }
    }
    private fun bracket(): Curve {
        val value = expression(0)
        require(take(')')) { "Missing closing parenthesis." }
        return value
    }
}
