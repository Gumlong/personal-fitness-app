package com.personalfitness.app.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantGatewayTest {
    @Test
    fun requestKeepsOnlyRecentTextHistoryAndCurrentImagesInOrder() {
        val request = buildAssistantRequest(
            model = "ep-test",
            history = List(10) { AssistantMessage(it % 2 == 0, "消息 $it") },
            text = "比较选中的体态照片",
            images = listOf(
                AssistantImage(byteArrayOf(-1, -40, -1, -39), "2026-11-01 体态照"),
                AssistantImage(byteArrayOf(-1, -40, 7, -1, -39), "2026-12-01 体态照"),
            ),
        )

        assertEquals("ep-test", request.getString("model"))
        assertFalse(request.getBoolean("stream"))
        assertFalse(request.getBoolean("store"))
        assertFalse(request.has("previous_response_id"))
        val input = request.getJSONArray("input")
        assertEquals(10, input.length())
        assertEquals("system", input.getJSONObject(0).getString("role"))
        assertEquals("消息 2", input.getJSONObject(1).getString("content"))
        assertEquals("assistant", input.getJSONObject(8).getString("role"))
        val current = input.getJSONObject(9).getJSONArray("content")
        assertEquals("比较选中的体态照片", current.getJSONObject(0).getString("text"))
        assertEquals("2026-11-01 体态照", current.getJSONObject(1).getString("text"))
        assertEquals("input_image", current.getJSONObject(2).getString("type"))
        assertEquals("data:image/jpeg;base64,/9j/2Q==", current.getJSONObject(2).getString("image_url"))
        assertEquals("2026-12-01 体态照", current.getJSONObject(3).getString("text"))
        assertEquals("data:image/jpeg;base64,/9gH/9k=", current.getJSONObject(4).getString("image_url"))
    }

    @Test
    fun responseExtractsOnlyFinalAssistantText() {
        val answer = parseAssistantAnswer(
            """
            {
              "status":"completed",
              "output":[
                {"type":"reasoning","summary":[{"type":"summary_text","text":"私有内容"}]},
                {"type":"message","role":"assistant","content":[
                  {"type":"output_text","text":"估算 300–400 千卡。"},
                  {"type":"output_text","text":"请补充克数。"}
                ]}
              ]
            }
            """.trimIndent(),
        )

        assertEquals("估算 300–400 千卡。\n请补充克数。", answer)
    }

    @Test
    fun incompleteResponseDoesNotExposePartialAnswerOrProviderError() {
        val failure = assertThrows(AssistantFailure::class.java) {
            parseAssistantAnswer(
                """
                {
                  "status":"incomplete",
                  "error":{"message":"请求中的敏感内容"},
                  "output":[{"type":"message","role":"assistant","content":[
                    {"type":"output_text","text":"部分回答"}
                  ]}]
                }
                """.trimIndent(),
            )
        }

        assertTrue(failure.message.orEmpty().contains("重试"))
        assertFalse(failure.message.orEmpty().contains("敏感内容"))
        assertFalse(failure.message.orEmpty().contains("部分回答"))
    }

    @Test
    fun overdueBalanceGivesLocalizedAccountGuidance() {
        val failure = assertThrows(AssistantFailure::class.java) {
            parseAssistantAnswer(
                """
                {"status":"failed","error":{
                  "code":"OperationDenied.ServiceOverdue",
                  "message":"Provider details include private request data."
                }}
                """.trimIndent(),
            )
        }

        assertTrue(failure.message.orEmpty().contains("余额"))
        assertFalse(failure.message.orEmpty().contains("private request data"))
    }

    @Test
    fun modelListUsesModalityAndResponseCapabilityAndKeepsNewestVersionsFirst() {
        val models = parseAssistantModels(
            """
            {"object":"list","data":[
              {"id":"doubao-visual-old", "created":100, "status":"Retiring",
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"Doubao-visual-chat","name":"Visual Chat","created":300,"status":"Published",
                "api_supported":{"responses":true},
                "modalities":{"input_modalities":["text","image","video"],"output_modalities":["text"]}},
              {"id":"Doubao-visual-chat","name":"Duplicate","created":200,
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"doubao-text-only","created":400,
                "modalities":{"input_modalities":["text"],"output_modalities":["text"]}},
              {"id":"doubao-image-maker","created":400,
                "modalities":{"input_modalities":["text","image"],"output_modalities":["image"]}},
              {"id":"doubao-without-text-input","created":400,
                "modalities":{"input_modalities":["image"],"output_modalities":["text"]}},
              {"id":"doubao-chat-endpoint-only","created":400,"api_supported":{"responses":false},
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"doubao-disabled-variant","api_supported":{"Responses API":{"status":"disabled"}},
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"doubao-retired","created":400,"status":"Shutdown",
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"doubao-metadata-missing","name":"Unknown","domain":"VLM","created":400},
              {"id":"visual-no-api-status","name":"Doubao Visual candidate","created":150,
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"id":"different-provider-visual","name":"Other visual model","created":400,
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}},
              {"name":"Missing ID","created":400,
                "modalities":{"input_modalities":["text","image"],"output_modalities":["text"]}}
            ]}
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                AssistantModel(id = "Doubao-visual-chat", name = "Visual Chat"),
                AssistantModel(id = "visual-no-api-status", name = "Doubao Visual candidate"),
                AssistantModel(id = "doubao-visual-old", name = "doubao-visual-old"),
            ),
            models,
        )
    }

    @Test
    fun emptyCatalogueIsDistinctFromAProviderError() {
        assertTrue(parseAssistantModels("""{"object":"list","data":[]}""").isEmpty())
        val failure = assertThrows(AssistantFailure::class.java) {
            parseAssistantModels(
                """{"error":{"code":"AuthenticationError","message":"private provider data"}}""",
            )
        }

        assertTrue(failure.message.orEmpty().contains("API Key"))
        assertFalse(failure.message.orEmpty().contains("private provider data"))
    }
}
