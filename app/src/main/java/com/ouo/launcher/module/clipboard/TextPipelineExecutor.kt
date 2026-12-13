package com.ouo.launcher.module.clipboard

/**
 * Executes a [TextPipeline] sequentially by piping each step's output into the next.
 */
object TextPipelineExecutor {

    fun execute(input: String, pipeline: TextPipeline): TransformResult {
        if (pipeline.steps.isEmpty()) {
            return TransformResult.Error("流程中没有任何步骤")
        }

        var current = input
        for ((index, step) in pipeline.steps.withIndex()) {
            val result = executeStep(current, step)
            when (result) {
                is TransformResult.Error -> {
                    return TransformResult.Error(
                        "第 ${index + 1} 步「${step.type.label}」失败：${result.message}"
                    )
                }
                is TransformResult.Success -> {
                    current = result.output
                }
            }
        }

        val stepChain = pipeline.steps.joinToString(" → ") { it.type.label }
        return TransformResult.Success(
            current,
            "流程「${pipeline.title}」完成（${pipeline.steps.size} 步：$stepChain）"
        )
    }

    private fun executeStep(input: String, step: PipelineStep): TransformResult {
        return when (step.type) {
            PipelineStepType.REGEX_EXTRACT -> ClipboardProcessor.regexExtract(
                input = input,
                patternText = step.pattern,
                ignoreCase = step.ignoreCase,
                multiline = step.multiline,
                dotAll = step.dotAll
            )
            PipelineStepType.REGEX_REPLACE -> ClipboardProcessor.regexReplace(
                input = input,
                patternText = step.pattern,
                replacement = step.replacement,
                ignoreCase = step.ignoreCase,
                multiline = step.multiline,
                dotAll = step.dotAll
            )
            PipelineStepType.BASE64_ENCODE -> ClipboardProcessor.base64Encode(
                input = input,
                urlSafe = step.urlSafe
            )
            PipelineStepType.BASE64_DECODE -> ClipboardProcessor.base64Decode(input)
            PipelineStepType.URL_ENCODE -> ClipboardProcessor.urlEncode(input)
            PipelineStepType.URL_DECODE -> ClipboardProcessor.urlDecode(input)
            PipelineStepType.EXPAND_URL -> HttpTextClient.expandShortUrl(input)
            PipelineStepType.HTTP_GET -> HttpTextClient.httpGet(
                urlTemplate = step.urlTemplate,
                input = input,
                rawHeaders = step.headers
            )
            PipelineStepType.HTTP_POST -> HttpTextClient.httpPost(
                urlTemplate = step.urlTemplate,
                bodyTemplate = step.bodyTemplate,
                input = input,
                contentType = step.contentType,
                rawHeaders = step.headers
            )
        }
    }
}
