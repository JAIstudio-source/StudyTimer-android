package com.madeby.JAI

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PyqBankRepositoryTest {

    @Test
    fun parseIndex_parsesSubjectsAndDifficultyCounts() {
        val raw = """
            {
              "version": 1,
              "exam": "jee_main",
              "examTitle": "JEE Main",
              "totalQuestions": 1795,
              "subjects": [
                {
                  "id": "physics",
                  "name": "Physics",
                  "total": 609,
                  "chapters": [
                    {
                      "id": "current_electricity",
                      "name": "Current Electricity",
                      "file": "physics/current_electricity.json",
                      "total": 23,
                      "easy": 8,
                      "medium": 15,
                      "hard": 0
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val idx = PyqBankRepository.parseIndex(raw)
        assertEquals(1, idx.version)
        assertEquals("JEE Main", idx.examTitle)
        assertEquals(1795, idx.totalQuestions)
        assertEquals(1, idx.subjects.size)
        assertEquals("Current Electricity", idx.subjects[0].chapters[0].name)
        assertEquals(8, idx.subjects[0].chapters[0].easy)
        assertEquals(15, idx.subjects[0].chapters[0].medium)
    }

    @Test
    fun parseChapterQuestions_parsesMcqAndNumericalQuestions() {
        val raw = """
            {
              "exam": "jee_main",
              "subject": "physics",
              "chapter": "Current Electricity",
              "questions": [
                {
                  "id": "P-20-Q7",
                  "type": "single_correct",
                  "diff": "easy",
                  "topic": "Current Electricity",
                  "subtopic": "KVL",
                  "q": "Find current ${'$'}I_1${'$'}",
                  "q_imgs": ["physics/image17.webp"],
                  "opts": ["0.2", "0.4", "0.5", "0.25"],
                  "ans": 1,
                  "num_ans": null,
                  "sol": "Apply Ohm's law",
                  "sol_imgs": ["physics/image18.webp"]
                },
                {
                  "id": "P-21-Q2",
                  "type": "numerical",
                  "diff": "medium",
                  "topic": "Current Electricity",
                  "subtopic": "Power",
                  "q": "Find power in W",
                  "q_imgs": [],
                  "opts": [],
                  "ans": null,
                  "num_ans": "12",
                  "sol": "P = I^2 R",
                  "sol_imgs": []
                }
              ]
            }
        """.trimIndent()

        val qs = PyqBankRepository.parseChapterQuestions(raw)
        assertEquals(2, qs.size)
        assertEquals("P-20-Q7", qs[0].id)
        assertEquals(1, qs[0].ans)
        assertNull(qs[0].numAns)
        assertEquals(listOf("physics/image17.webp"), qs[0].qImgs)

        assertEquals("P-21-Q2", qs[1].id)
        assertNull(qs[1].ans)
        assertEquals("12", qs[1].numAns)
    }
}
