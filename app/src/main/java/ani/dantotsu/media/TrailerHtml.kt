package ani.dantotsu.media

/** Embedded-player and thumbnail-placeholder pages for the media trailer WebView. */
internal fun trailerPlayerHtml(trailerId: String): String = """
                        <!DOCTYPE html>
                        <html>
                        <head>
                            <meta name="viewport" content="width=device-width, initial-scale=1.0">
                            <style>
                                * {
                                    margin: 0;
                                    padding: 0;
                                    box-sizing: border-box;
                                    -webkit-tap-highlight-color: transparent;
                                }
                                html, body {
                                    width: 100%;
                                    height: 100%;
                                    background: #000;
                                    overflow: hidden;
                                }
                                iframe {
                                    width: 100%;
                                    height: 100%;
                                    border: none;
                                    display: block;
                                }
                            </style>
                        </head>
                        <body>
                            <iframe
                                src="https://www.youtube-nocookie.com/embed/${trailerId}?autoplay=1&rel=0&modestbranding=1&controls=1&fs=0"
                                allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                                frameborder="0">
                            </iframe>
                        </body>
                        </html>
                    """.trimIndent()

internal fun trailerPlaceholderHtml(trailerId: String): String = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <style>
                        * {
                            margin: 0;
                            padding: 0;
                            box-sizing: border-box;
                            -webkit-tap-highlight-color: transparent;
                            -webkit-touch-callout: none;
                            -webkit-user-select: none;
                            user-select: none;
                        }
                        body, html {
                            width: 100%;
                            height: 100%;
                            background: #000;
                            overflow: hidden;
                        }
                        .container {
                            position: relative;
                            width: 100%;
                            height: 100%;
                            display: flex;
                            align-items: center;
                            justify-content: center;
                            cursor: pointer;
                        }
                        .thumbnail {
                            position: absolute;
                            top: 0;
                            left: 0;
                            width: 100%;
                            height: 100%;
                            object-fit: cover;
                        }
                        .play-button {
                            position: relative;
                            width: 68px;
                            height: 48px;
                            background: rgba(33, 33, 33, 0.8);
                            border-radius: 12px;
                            display: flex;
                            align-items: center;
                            justify-content: center;
                            z-index: 1;
                            transition: background 0.2s;
                        }
                        .play-button:hover {
                            background: #f00;
                        }
                        .play-icon {
                            width: 0;
                            height: 0;
                            border-style: solid;
                            border-width: 10px 0 10px 18px;
                            border-color: transparent transparent transparent #fff;
                        }
                    </style>
                </head>
                <body>
                    <div class="container" onclick="Android.loadVideo()">
                        <img class="thumbnail" src="https://img.youtube.com/vi/${trailerId}/hqdefault.jpg" alt="Trailer">
                        <div class="play-button">
                            <div class="play-icon"></div>
                        </div>
                    </div>
                </body>
                </html>
            """.trimIndent()
