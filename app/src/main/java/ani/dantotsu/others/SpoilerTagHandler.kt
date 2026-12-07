package ani.dantotsu.others

import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.RenderProps
import io.noties.markwon.html.HtmlTag
import io.noties.markwon.html.tag.SimpleTagHandler

/**
 * Handles HTML spoiler tags per AniList November 2026 specifications:
 * - `<span class="markdown-spoiler" data-label="Label">...</span>`
 * - `<div class="markdown-spoiler" data-label="Label">...</div>`
 * - `<div rel="spoiler">...</div>`
 */
class SpoilerTagHandler : SimpleTagHandler() {
    override fun getSpans(
        configuration: MarkwonConfiguration,
        renderProps: RenderProps,
        tag: HtmlTag
    ): Any? {
        val attrs = tag.attributes()
        val classes = attrs["class"]?.split(Regex("\\s+")).orEmpty()
        val isSpoiler = "markdown-spoiler" in classes || "markdown_spoiler" in classes || attrs["rel"] == "spoiler"
        if (!isSpoiler) return null

        val label = attrs["data-label"]?.trim()?.takeIf { it.isNotEmpty() }
        return SpoilerPlugin.SpoilerMarkerSpan(label)
    }

    override fun supportedTags(): Collection<String> = setOf("span", "div")
}
