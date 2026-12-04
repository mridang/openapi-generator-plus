// Kotlin hard and soft keywords from https://kotlinlang.org/docs/keyword-reference.html
// (modifier keywords are legal identifiers and are not reserved, see reserved-words/kotlin.txt)
val keywords = listOf(
    // Hard keywords
    "as", "break", "class", "continue", "do", "else", "false", "for",
    "fun", "if", "in", "interface", "is", "null", "object", "package",
    "return", "super", "this", "throw", "true", "try", "typealias",
    "typeof", "val", "var", "when", "while",
    // Soft keywords
    "by", "catch", "constructor", "delegate", "dynamic", "field", "file",
    "finally", "get", "import", "init", "param", "property", "receiver",
    "set", "setparam", "where"
)
keywords.forEach { println(it) }
