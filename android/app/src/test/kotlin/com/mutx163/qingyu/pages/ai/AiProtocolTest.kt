package com.mutx163.qingyu.pages.ai

import org.junit.Assert.*
import org.junit.Test
import com.mutx163.qingyu.core.MiniJson
import java.time.LocalDate

class AiProtocolTest {
    @Test fun endpointPreservesBasePath() {
        assertEquals("https://example.com/proxy/v1/chat/completions", AiEndpoint("a", "School", "https://example.com/proxy/v1/", "vision").completionUrl)
    }

    @Test fun rejectsCleartextAndCredentialUrls() {
        for (url in listOf("http://example.com", "https://user:pass@example.com", "https://example.com?key=secret")) {
            assertThrows(IllegalArgumentException::class.java) { AiEndpoint("a", "School", url, "vision") }
        }
    }

    @Test fun omittedParametersRemainOmitted() {
        val request = AiProtocol.request(AiEndpoint("a", "School", "https://example.com", "vision"), listOf(AiMessage("user", "hi")))
        assertFalse(request.contains("temperature"))
        assertFalse(request.contains("max_tokens"))
        assertTrue(request.contains("vision"))
    }

    @Test fun parsesQueryAndRejectsUnknownOperation() {
        val reply = AiProtocol.reply("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"action\":\"query_schedule\",\"from\":\"2027-01-04\",\"to\":\"2027-01-05\"}"}}]}""")
        assertEquals("query_schedule", reply.command?.action)
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.command("""{"action":"execute_shell","command":"delete"}""") }
    }

    @Test fun refusesTruncatedResponseEvenWhenTextIsValid() {
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.reply("""{"choices":[{"finish_reason":"length","message":{"content":"{}"}}]}""") }
    }
    @Test fun rejectsUnknownFieldsAndNestedBatches() {
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.command("""{"action":"reply","shell":"run"}""") }
        assertThrows(IllegalArgumentException::class.java) { AiProtocol.command("""{"action":"propose_changes","changes":[{"action":"propose_changes","changes":[{"action":"delete_course","id":"a"}]}]}""") }
    }
    @Test fun missingImageFieldsRemainUnknown() {
        val command = AiProtocol.command("""{"action":"add_course","name":"Math"}""")
        assertNull(command.dayOfWeek)
        assertNull(command.startSection)
        assertNull(command.weeks)
    }

    @Test fun partialImportKeepsSavedCoursesAndFailedBindingAsSeparateResults() {
        val fact = AiOperationFact("request", "import", "school", "timetable_import",
            AiOperationResult.Completed("{}"), outcomes = linkedMapOf("courseStatus" to "saved", "bindingStatus" to "stale"))
        assertEquals(listOf(AiStrings.stepCourses.text to AiStrings.stepCompleted.text,
            AiStrings.stepBinding.text to AiStrings.stepFailed.text), fact.steps)
        assertNotEquals(AiStrings.success.text, fact.summary)
    }

    @Test fun historyRetainsAttachmentMetadataWithoutPersistingImageDataOrChangingChatProtocol() {
        val message = AiMessage("user", "Read these files", imageUrls = listOf("data:image/png;base64,c2FtcGxl"),
            attachments = listOf(AiAttachmentInfo("exam.pdf", "application/pdf", 3), AiAttachmentInfo("week.png", "image/png")))
        val encoded = AiConversation(profileId = "school", title = "Import", date = LocalDate.of(2027, 1, 2), messages = listOf(message)).encode()
        assertFalse(encoded.contains("base64"))
        val stored = ((MiniJson.parse(encoded) as Map<*, *>)["messages"] as List<*>).single() as Map<*, *>
        val attachments = (stored["attachments"] as List<*>).map { it as Map<*, *> }
        assertEquals(listOf("exam.pdf", "week.png"), attachments.map { it["name"] })
        assertEquals("application/pdf", attachments.first()["mimeType"])
        assertEquals(3, (attachments.first()["page"] as Number).toInt())
        assertNull(attachments.last()["page"])
        val request = MiniJson.parse(AiProtocol.request(AiEndpoint("s", "School", "https://example.com", "vision"), listOf(message))) as Map<*, *>
        val sent = (request["messages"] as List<*>).single() as Map<*, *>
        assertEquals(setOf("role", "content"), sent.keys)
        val image = (sent["content"] as List<*>).last() as Map<*, *>
        assertEquals("data:image/png;base64,c2FtcGxl", (image["image_url"] as Map<*, *>)["url"])
    }

    @Test fun systemConfirmationRemainsStartedInSummaryAndStepDetails() {
        for (status in listOf("waiting_system_confirmation", "notification_settings_opened")) {
            val fact = AiOperationFact("request", "operation", "school", "app_update",
                AiOperationResult.Completed("{}"), outcomes = mapOf("status" to status, "interactionStatus" to status))
            assertEquals(AiStrings.operationStarted.text, fact.summary)
            assertEquals(listOf(AiStrings.stepInteraction.text to AiStrings.stepStarted.text), fact.steps)
        }
    }
}
