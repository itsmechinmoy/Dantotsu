package ani.dantotsu.util

import ani.dantotsu.getYoutubeId
import ani.dantotsu.util.ColorEditor.Companion.toCssColor

class AniMarkdown { //istg anilist has the worst api
    companion object {
        private fun String.convertNestedImageToHtml(): String {
            val regex = """\[!\[(.*?)]\((.*?)\)]\((.*?)\)""".toRegex()
            return regex.replace(this) { matchResult ->
                val altText = matchResult.groupValues[1]
                val imageUrl = matchResult.groupValues[2]
                val linkUrl = matchResult.groupValues[3]
                """<a href="$linkUrl"><img src="$imageUrl" alt="$altText"></a>"""
            }
        }

        private fun String.convertImageToHtml(): String {
            val regex = """!\[(.*?)]\((.*?)\)""".toRegex()
            val anilistRegex = """img\d*\((.*?)\)""".toRegex()
            val markdownImage = regex.replace(this) { matchResult ->
                val altText = matchResult.groupValues[1]
                val imageUrl = matchResult.groupValues[2]
                """<img src="$imageUrl" alt="$altText">"""
            }
            return anilistRegex.replace(markdownImage) { matchResult ->
                val imageUrl = matchResult.groupValues[1]
                """<img src="$imageUrl" alt="Image">"""
            }
        }

        private fun String.convertLinkToHtml(): String {
            val regex = """\[(.*?)]\((.*?)\)""".toRegex()
            return regex.replace(this) { matchResult ->
                val linkText = matchResult.groupValues[1]
                val linkUrl = matchResult.groupValues[2]
                """<a href="$linkUrl">$linkText</a>"""
            }
        }

        private fun String.convertYoutubeToHtml(interactive: Boolean = false): String {
            val divRegex = """<div class='youtube' id='(.*?)'></div>""".toRegex()
            val markdownRegex = """youtube\((.*?)\)""".toRegex()

            fun getYoutubeEmbedHtml(url: String): String {
                val id = getYoutubeId(url)
                return if (id.isNotEmpty()) {
                    if (interactive) {
                        """<div class="yt-embed" data-id="$id" onclick="this.innerHTML='<iframe src=\'https://www.youtube-nocookie.com/embed/$id?autoplay=1&amp;rel=0&amp;modestbranding=1&amp;controls=1\' allow=\'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture\' allowfullscreen frameborder=\'0\'></iframe>';"><img src="https://img.youtube.com/vi/$id/hqdefault.jpg" alt="$url"><div class="yt-play-btn"><div class="yt-play-icon"></div></div></div>""".trimIndent()
                    } else {
                        """<div>
                        <a href="https://www.youtube.com/watch?v=$id"><img src="https://i3.ytimg.com/vi/$id/maxresdefault.jpg" alt="$url"></a>
                        <align center>
                        <a href="https://www.youtube.com/watch?v=$id">Youtube Link</a>
                        </align>
                        </div>""".trimIndent()
                    }
                } else {
                    """<a href="$url">Youtube Video</a>"""
                }
            }

            val step1 = markdownRegex.replace(this) { matchResult ->
                getYoutubeEmbedHtml(matchResult.groupValues[1])
            }
            return divRegex.replace(step1) { matchResult ->
                getYoutubeEmbedHtml(matchResult.groupValues[1])
            }
        }

        private fun String.convertWebmToHtml(): String {
            val regex = """webm\((.*?)\)""".toRegex()
            return regex.replace(this) { matchResult ->
                val videoUrl = matchResult.groupValues[1]
                """<video src="$videoUrl" controls loop muted autoplay></video>"""
            }
        }

        private val RAW_SPOILER_REGEX = Regex("""~!(?:\{([^}\r\n<>]*)\})?([\s\S]+?)!~""")

        private fun String.convertRawSpoilersToHtml(): String {
            return RAW_SPOILER_REGEX.replace(this) { match ->
                val rawLabel = match.groupValues[1].trim()
                val body = match.groupValues[2]
                val labelAttr = if (rawLabel.isNotEmpty()) {
                    val escaped = rawLabel
                        .replace("&", "&amp;")
                        .replace("\"", "&quot;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    """ data-label="$escaped""""
                } else {
                    ""
                }
                """<span class="markdown-spoiler"$labelAttr>$body</span>"""
            }
        }

        private fun String.replaceLeftovers(): String {
            return this.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("<pre>", "")
                .replace("`", "")
                .replace("~", "")
                .replace(">\n<", "><")
                .replace("\n", "<br>")
        }

        private fun String.underlineToHtml(): String {
            return this.replace("(?s)___(.*?)___".toRegex(), "<br><em><strong>$1</strong></em><br>")
                .replace("(?s)__(.*?)__".toRegex(), "<br><strong>$1</strong><br>")
                .replace("(?s)\\s+_([^_]+)_\\s+".toRegex(), "<em>$1</em>")
        }

        // Adjacent inline images render as tiny thumbnails side by side; stack them instead.
        private fun String.stackConsecutiveImages(): String {
            return replace(Regex("""(<img[^>]*>)\s*(?=<img)"""), "$1<br>")
        }

        private fun String.convertCenterToHtml(): String {
            val regex = """~~~(.*?)~~~""".toRegex()
            return regex.replace(this) { matchResult ->
                val centerText = matchResult.groupValues[1]
                """<align center>$centerText</align>"""
            }
        }

        fun getBasicAniHTML(html: String): String {
            return html
                .convertNestedImageToHtml()
                .convertImageToHtml()
                .convertLinkToHtml()
                .convertYoutubeToHtml()
                .convertWebmToHtml()
                .convertCenterToHtml()
                .convertRawSpoilersToHtml()
                .replaceLeftovers()
                .underlineToHtml()
                .stackConsecutiveImages()
        }

        fun getFullAniHTML(
            html: String,
            textColor: Int,
            isProfileBio: Boolean = false,
            profileColor: String? = null
        ): String {
            val accentCss = resolveProfileAccent(profileColor)
            val preparedInput = if (isProfileBio) sanitizeBioAndConvertRawSpoilers(html) else html
            val rawContentHtml = preparedInput
                .convertNestedImageToHtml()
                .convertImageToHtml()
                .convertLinkToHtml()
                .convertYoutubeToHtml(interactive = true)
                .convertWebmToHtml()
                .convertCenterToHtml()
                .convertRawSpoilersToHtml()
                .replaceLeftovers()
                .underlineToHtml()
            val contentHtml = if (isProfileBio) {
                convertProfileBioSpoilerTags(rawContentHtml)
            } else {
                rawContentHtml
            }
            val bioCss = if (isProfileBio) {
                """
            img {
                max-width: 100%;
                vertical-align: middle;
            }
            img:not([height]) {
                height: auto;
            }
            [align="center"], center, align[center] {
                display: block;
                text-align: center;
            }
            [align="left"] {
                display: block;
                text-align: left;
            }
            [align="right"] {
                display: block;
                text-align: right;
            }
            blockquote {
                margin: 12px 0;
                padding: 8px 14px;
                border-left: 4px solid ${accentCss};
                background: rgba(128, 128, 128, 0.14);
                border-radius: 0 6px 6px 0;
            }
            blockquote > :first-child { margin-top: 0; }
            blockquote > :last-child { margin-bottom: 0; }
            .ani-spoiler-wrap {
                display: inline-block;
                max-width: 100%;
                margin: 6px 0;
            }
            .ani-spoiler-btn {
                display: inline-block;
                background: rgba(128, 128, 128, 0.22);
                color: ${textColor.toCssColor()};
                border: 1px solid rgba(128, 128, 128, 0.35);
                border-radius: 6px;
                padding: 6px 12px;
                font-size: 0.9em;
                font-weight: 600;
                cursor: pointer;
                margin: 4px auto;
            }
            .ani-spoiler-body {
                margin-top: 6px;
                max-width: 100%;
            }
                """.trimIndent()
            } else {
                """
            img {
                max-width: 100%;
                height: auto; /* Maintain aspect ratio */
            }
                """.trimIndent()
            }
            val bioScript = if (isProfileBio) {
                """
<script>
(function() {
    var btns = document.querySelectorAll('.ani-spoiler-btn');
    for (var i = 0; i < btns.length; i++) {
        btns[i].addEventListener('click', function() {
            var body = this.nextElementSibling;
            if (!body) return;
            var showing = body.style.display !== 'none';
            body.style.display = showing ? 'none' : 'inline-block';
            this.textContent = showing
                ? (this.getAttribute('data-show') || 'Spoiler, click to view')
                : (this.getAttribute('data-hide') || 'Hide spoiler');
        });
    }
})();
// While the profile list scrolls, only the bio's SVGs are hidden (their animation is redrawn every
// frame); text, pictures and GIFs stay. visibility keeps the layout, so nothing jumps.
(function() {
    var style = document.createElement('style');
    style.textContent = 'html.dt-svg-paused .dt-svg { visibility: hidden !important; }';
    document.head.appendChild(style);
    function isSvgUrl(u) { return !!u && /svg/i.test(u); }
    function isAnimatedInline(svg) {
        return !!svg.querySelector('animate, animateTransform, animateMotion, set') ||
            /animation|@keyframes/i.test(svg.innerHTML);
    }
    function mark() {
        var imgs = document.querySelectorAll('img, object, embed');
        for (var i = 0; i < imgs.length; i++) {
            var el = imgs[i];
            if (isSvgUrl(el.currentSrc || el.src || el.data || el.getAttribute('src'))) el.classList.add('dt-svg');
        }
        var svgs = document.querySelectorAll('svg');
        for (var j = 0; j < svgs.length; j++) {
            if (!svgs[j].parentNode.closest || !svgs[j].parentNode.closest('svg')) {
                if (isAnimatedInline(svgs[j])) svgs[j].classList.add('dt-svg');
            }
        }
    }
    window.dtSetSvgPaused = function(paused) {
        mark();
        document.documentElement.classList.toggle('dt-svg-paused', paused);
        var svgs = document.querySelectorAll('svg.dt-svg');
        for (var k = 0; k < svgs.length; k++) {
            try { if (paused) svgs[k].pauseAnimations(); else svgs[k].unpauseAnimations(); } catch (e) {}
        }
    };
    mark();
})();
</script>
                """.trimIndent()
            } else {
                ""
            }

            val returnHtml = """
            <html>
<head>
    <meta name="viewport" content="width=device-width, initial-scale=1.0, charset=UTF-8">
        <style>
            body {
                background-color: transparent;
                color: ${textColor.toCssColor()};
                margin: 0;
                padding: 0;
                max-width: 100%;
                overflow-x: hidden; /* Prevent horizontal scrolling */
            }
$bioCss
            video {
                max-width: 100%;
                height: auto; /* Maintain aspect ratio */
            }
            a {
                color: ${if (isProfileBio) accentCss else textColor.toCssColor()};
            }
            .yt-embed {
                position: relative;
                width: 100%;
                aspect-ratio: 16 / 9;
                background: #000;
                border-radius: 12px;
                overflow: hidden;
                cursor: pointer;
                display: flex;
                align-items: center;
                justify-content: center;
                margin: 12px 0;
                -webkit-tap-highlight-color: transparent;
            }
            .yt-embed img {
                width: 100%;
                height: 100%;
                object-fit: cover;
            }
            .yt-play-btn {
                position: absolute;
                width: 68px;
                height: 48px;
                background: rgba(255, 0, 0, 0.85);
                border-radius: 12px;
                display: flex;
                align-items: center;
                justify-content: center;
                box-shadow: 0 4px 12px rgba(0,0,0,0.5);
                pointer-events: none;
            }
            .yt-play-icon {
                width: 0;
                height: 0;
                border-left: 20px solid white;
                border-top: 12px solid transparent;
                border-bottom: 12px solid transparent;
                margin-left: 4px;
            }
            .yt-embed iframe {
                position: absolute;
                top: 0;
                left: 0;
                width: 100%;
                height: 100%;
                border: none;
            }
        </style>
</head>
<body>$contentHtml$bioScript</body>
</html>
    """.trimIndent()
            return returnHtml
        }

        // AniList profile highlight colours (named) or a custom hex value.
        private fun resolveProfileAccent(color: String?): String {
            val value = color?.trim().orEmpty()
            if (value.matches(Regex("^#[0-9a-fA-F]{3,8}$"))) return value
            return when (value.lowercase()) {
                "purple" -> "#c063ff"
                "pink" -> "#fc9dd6"
                "orange" -> "#ef881a"
                "red" -> "#e13333"
                "green" -> "#4cca51"
                "gray" -> "#677b94"
                else -> "#3db4f2"
            }
        }

        private fun sanitizeBioAndConvertRawSpoilers(raw: String): String {
            var cleaned = raw
                .replace(Regex("""(?is)<script\b[\s\S]*?</script\s*>"""), "")
                .replace(Regex("""(?is)\s+on[a-z]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)"""), "")
            cleaned = Regex("""~!([\s\S]*?)!~""").replace(cleaned) { match ->
                "<span class=\"markdown_spoiler\">${match.groupValues[1]}</span>"
            }
            return cleaned
        }

        private fun convertProfileBioSpoilerTags(html: String): String {
            val spoilerOpenRegex = Regex(
                """<(span|div)\b[^>]*(?:class\s*=\s*['"]?[^'">]*markdown[-_]spoiler[^'">]*['"]?|rel\s*=\s*['"]?spoiler['"]?)[^>]*>""",
                RegexOption.IGNORE_CASE
            )
            val dataLabelRegex = Regex("""data-label\s*=\s*['"]([^'"]*)['"]""", RegexOption.IGNORE_CASE)
            val anchorOpenRegex = Regex("""<a\b""", RegexOption.IGNORE_CASE)
            val anchorCloseRegex = Regex("""</a\s*>""", RegexOption.IGNORE_CASE)

            val out = StringBuilder(html.length + 128)
            var cursor = 0
            while (cursor < html.length) {
                val open = spoilerOpenRegex.find(html, cursor) ?: break
                val start = open.range.first
                val innerStart = open.range.last + 1
                val tagName = open.groupValues[1].lowercase()
                val tagMatcher = Regex("""<(/?)$tagName\b[^>]*>""", RegexOption.IGNORE_CASE)

                var depth = 1
                var innerEnd = html.length
                var after = html.length
                for (m in tagMatcher.findAll(html, innerStart)) {
                    depth += if (m.groupValues[1] == "/") -1 else 1
                    if (depth == 0) {
                        innerEnd = m.range.first
                        after = m.range.last + 1
                        break
                    }
                }

                var inner = html.substring(innerStart, innerEnd)
                val surplusAnchors =
                    anchorCloseRegex.findAll(inner).count() - anchorOpenRegex.findAll(inner).count()
                if (surplusAnchors > 0) {
                    var removed = 0
                    inner = anchorCloseRegex.replace(inner) { m ->
                        if (removed < surplusAnchors) {
                            removed++
                            ""
                        } else {
                            m.value
                        }
                    }
                }

                val label = dataLabelRegex.find(open.value)?.groupValues?.get(1)?.trim().orEmpty()
                val escapedLabel = label
                    .replace("&", "&amp;")
                    .replace("\"", "&quot;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                val showText = if (escapedLabel.isNotEmpty()) {
                    "Spoiler ($escapedLabel), click to view"
                } else {
                    "Spoiler, click to view"
                }
                val hideText = if (escapedLabel.isNotEmpty()) {
                    "Hide spoiler ($escapedLabel)"
                } else {
                    "Hide spoiler"
                }

                out.append(html, cursor, start)
                if (surplusAnchors > 0) {
                    out.append("</a>".repeat(surplusAnchors))
                }
                out.append("<span class=\"ani-spoiler-wrap\">")
                out.append("<button type=\"button\" class=\"ani-spoiler-btn\" data-show=\"$showText\" data-hide=\"$hideText\">$showText</button>")
                out.append("<span class=\"ani-spoiler-body\" style=\"display:none;\">")
                out.append(inner)
                out.append("</span></span>")
                cursor = after
            }
            if (cursor == 0) return html
            out.append(html, cursor, html.length)
            return out.toString()
        }
    }
}
