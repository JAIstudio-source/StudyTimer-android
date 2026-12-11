package com.madeby.JAI

enum class PyqExam(
    val id: String,
    val title: String,
    val badge: String,
    val subtitle: String
) {
    JEE_MAIN("jee_main", "JEE Main", "JEE MAIN", "Physics, Chemistry & Mathematics"),
    NEET("neet", "NEET", "NEET UG", "Physics, Chemistry & Biology"),
    CA_FOUNDATION("ca_foundation", "CA Foundation", "CA FOUNDATION", "Accounting, Law, Quant & Economics")
}

data class PyqBankChapter(
    val id: String,
    val name: String,
    val file: String,
    val total: Int,
    val easy: Int,
    val medium: Int,
    val hard: Int,
    val version: Int = 1
)

data class PyqBankSubject(
    val id: String,
    val name: String,
    val total: Int,
    val chapters: List<PyqBankChapter>
)

data class PyqBankIndex(
    val version: Int,
    val exam: String,
    val examTitle: String,
    val totalQuestions: Int,
    val subjects: List<PyqBankSubject>
)

data class PyqBankQuestion(
    val id: String,
    val type: String,
    val difficulty: String,
    val topic: String,
    val subtopic: String,
    val q: String,
    val qImgs: List<String>,
    val opts: List<String>,
    val optImgs: List<List<String>> = emptyList(),
    val ans: Int?,
    val numAns: String?,
    val sol: String,
    val solImgs: List<String>
)
