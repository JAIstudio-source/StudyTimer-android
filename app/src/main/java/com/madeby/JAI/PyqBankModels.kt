package com.madeby.JAI

data class PyqBankChapter(
    val id: String,
    val name: String,
    val file: String,
    val total: Int,
    val easy: Int,
    val medium: Int,
    val hard: Int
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
    val ans: Int?,
    val numAns: String?,
    val sol: String,
    val solImgs: List<String>
)
