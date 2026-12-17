package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.core.inference.tools.PromptToolProtocol.Scan
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptToolProtocolTest {
    private val calculator = ToolSpec(
        name = "calculator",
        description = "Exact math.",
        parameters = listOf(ToolParameter("expression", "What to work out, like 12 * 7"))
    )
    private val snapshot = ToolSpec(name = "device_snapshot", description = "Phone status.", parameters = emptyList())
    private val names = setOf("calculator", "device_snapshot")

    @Test fun instructionsNameEveryToolTheCallFormatAndItsArguments() {
        val text = PromptToolProtocol.instructions(listOf(calculator, snapshot))
        assertTrue(text.contains("<tool_call>"))
        assertTrue(text.contains("</tool_call>"))
        assertTrue(text.contains("calculator(expression): Exact math."))
        assertTrue(text.contains("expression: What to work out, like 12 * 7"))
        assertTrue(text.contains("device_snapshot(): Phone status."))
    }

    @Test fun plainAnswersAreShownAsTheyStream() {
        assertEquals(Scan.Text("Paris is the capital."), PromptToolProtocol.scan("Paris is the capital.", names, finished = false))
    }

    @Test fun theStartOfACallIsHiddenUntilItIsComplete() {
        assertEquals(Scan.Pending, PromptToolProtocol.scan("<tool", names, finished = false))
        assertEquals(Scan.Pending, PromptToolProtocol.scan("  <tool_call>{\"name\": \"calcu", names, finished = false))
        assertEquals(Scan.Pending, PromptToolProtocol.scan("", names, finished = false))
    }

    @Test fun aCompleteTaggedCallIsReadWithStringArguments() {
        val scan = PromptToolProtocol.scan(
            "<tool_call>{\"name\": \"calculator\", \"arguments\": {\"expression\": \"12 * 7\"}}</tool_call>",
            names,
            finished = false
        )
        assertEquals(Scan.Call(ToolCallRequest("calculator", mapOf("expression" to "12 * 7"))), scan)
    }

    @Test fun commonModelVariantsAreAccepted() {
        val expected = Scan.Call(ToolCallRequest("calculator", mapOf("expression" to "2+2")))
        // Llama-style "parameters", a code fence, and a missing closing tag once the model stops.
        assertEquals(expected, PromptToolProtocol.scan("{\"name\":\"calculator\",\"parameters\":{\"expression\":\"2+2\"}}", names, finished = true))
        assertEquals(expected, PromptToolProtocol.scan("```json\n{\"name\":\"calculator\",\"arguments\":{\"expression\":\"2+2\"}}\n```", names, finished = true))
        assertEquals(expected, PromptToolProtocol.scan("<tool_call>{\"name\":\"calculator\",\"arguments\":{\"expression\":\"2+2\"}}", names, finished = true))
        // Arguments sent as a JSON string, and numbers, still become text.
        assertEquals(expected, PromptToolProtocol.scan("<tool_call>{\"name\":\"calculator\",\"arguments\":\"{\\\"expression\\\":\\\"2+2\\\"}\"}</tool_call>", names, finished = false))
        assertEquals(
            Scan.Call(ToolCallRequest("calculator", mapOf("expression" to "4"))),
            PromptToolProtocol.scan("<tool_call>{\"name\":\"calculator\",\"arguments\":{\"expression\":4}}</tool_call>", names, finished = false)
        )
    }

    @Test fun aToolWithoutArgumentsNeedsNoArgumentObject() {
        assertEquals(
            Scan.Call(ToolCallRequest("device_snapshot", emptyMap())),
            PromptToolProtocol.scan("<tool_call>{\"name\": \"device_snapshot\"}</tool_call>", names, finished = false)
        )
    }

    @Test fun preambleBeforeACallIsDroppedOnceTheCallStarts() {
        val scan = PromptToolProtocol.scan(
            "Let me check. <tool_call>{\"name\":\"device_snapshot\",\"arguments\":{}}</tool_call>",
            names,
            finished = false
        )
        assertEquals(Scan.Call(ToolCallRequest("device_snapshot", emptyMap())), scan)
        assertEquals(Scan.Text("Let me check. "), PromptToolProtocol.scan("Let me check. <tool_", names, finished = false))
    }

    @Test fun unknownToolsAndBrokenJsonAreReportedBackToTheModel() {
        val unknown = PromptToolProtocol.scan("<tool_call>{\"name\":\"send_email\",\"arguments\":{}}</tool_call>", names, finished = false)
        assertTrue(unknown is Scan.Invalid && unknown.reason.contains("send_email"))
        val broken = PromptToolProtocol.scan("<tool_call>{\"name\": calculator</tool_call>", names, finished = false)
        assertTrue(broken is Scan.Invalid)
    }

    @Test fun ordinaryJsonAnswersStayVisibleOnceComplete() {
        val json = "{\"city\": \"Paris\", \"population\": 2100000}"
        assertEquals(Scan.Pending, PromptToolProtocol.scan("{\"city\": \"Par", names, finished = false))
        assertEquals(Scan.Text(json), PromptToolProtocol.scan(json, names, finished = false))
        assertEquals(Scan.Text("{\"city\": \"Par"), PromptToolProtocol.scan("{\"city\": \"Par", names, finished = true))
    }

    @Test fun callTextAndResultMessagesAreCanonical() {
        val call = PromptToolProtocol.callText(ToolCallRequest("calculator", mapOf("expression" to "1+1")))
        assertTrue(call.startsWith("<tool_call>") && call.endsWith("</tool_call>"))
        val json = JSONObject(call.removePrefix("<tool_call>").removeSuffix("</tool_call>"))
        assertEquals("calculator", json.getString("name"))
        assertEquals("1+1", json.getJSONObject("arguments").getString("expression"))

        val result = PromptToolProtocol.resultMessage("calculator", "1 + 1 = 2")
        assertTrue(result.contains("<tool_result name=\"calculator\">\n1 + 1 = 2\n</tool_result>"))
    }

    @Test fun toolSpecsBecomeOpenApiJson() {
        val json = calculator.toJson()
        assertEquals("calculator", json.getString("name"))
        assertEquals("Exact math.", json.getString("description"))
        val parameters = json.getJSONObject("parameters")
        assertEquals("object", parameters.getString("type"))
        assertEquals("string", parameters.getJSONObject("properties").getJSONObject("expression").getString("type"))
        assertEquals("expression", parameters.getJSONArray("required").getString(0))
        assertEquals(0, snapshot.toJson().getJSONObject("parameters").getJSONObject("properties").length())
    }
}
