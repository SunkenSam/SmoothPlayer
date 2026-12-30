package com.sunkensam.smoothplayer.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp vector icons (Material Symbols Rounded style + custom bracketed
 * double-triangle transport icons and Smooth Player logo mark) replacing all
 * font/emoji glyphs (Plan 0, 2B, 2C, 4.3).
 */
object SmoothIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()
    }

    private fun ImageVector.Builder.strokePath(
        strokeWidth: Float = 1.9f,
        color: Color = Color.White,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) = path(
        fill = null,
        stroke = SolidColor(color),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )

    private fun ImageVector.Builder.fillPath(
        color: Color = Color.White,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) = path(
        fill = SolidColor(color),
        pathBuilder = block,
    )

    val Play: ImageVector by lazy {
        icon("Play") {
            fillPath {
                moveTo(8f, 6.2f)
                curveTo(8f, 5.4f, 8.9f, 4.9f, 9.6f, 5.3f)
                lineTo(18.6f, 11.1f)
                curveTo(19.3f, 11.5f, 19.3f, 12.5f, 18.6f, 12.9f)
                lineTo(9.6f, 18.7f)
                curveTo(8.9f, 19.1f, 8f, 18.6f, 8f, 17.8f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            fillPath {
                moveTo(7.5f, 5.5f); lineTo(10.2f, 5.5f); lineTo(10.2f, 18.5f); lineTo(7.5f, 18.5f); close()
                moveTo(13.8f, 5.5f); lineTo(16.5f, 5.5f); lineTo(16.5f, 18.5f); lineTo(13.8f, 18.5f); close()
            }
        }
    }

    /** Concept 1 custom bracketed double-triangle rewind icon. */
    val SkipBack: ImageVector by lazy {
        icon("SkipBack") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(5.2f, 6f); lineTo(5.2f, 18f)
            }
            fillPath {
                moveTo(12.2f, 7.2f); lineTo(6.4f, 12f); lineTo(12.2f, 16.8f); close()
                moveTo(18.8f, 7.2f); lineTo(13.0f, 12f); lineTo(18.8f, 16.8f); close()
            }
        }
    }

    /** Concept 1 custom bracketed double-triangle forward icon. */
    val SkipForward: ImageVector by lazy {
        icon("SkipForward") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(18.8f, 6f); lineTo(18.8f, 18f)
            }
            fillPath {
                moveTo(11.8f, 7.2f); lineTo(17.6f, 12f); lineTo(11.8f, 16.8f); close()
                moveTo(5.2f, 7.2f); lineTo(11.0f, 12f); lineTo(5.2f, 16.8f); close()
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            strokePath(strokeWidth = 2.1f) {
                moveTo(19f, 12f); lineTo(5f, 12f)
                moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(9.5f, 6.5f); lineTo(15f, 12f); lineTo(9.5f, 17.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath(strokeWidth = 2.1f) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath(strokeWidth = 2.4f) {
                moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            strokePath(strokeWidth = 2.2f) {
                moveTo(12f, 5.5f); lineTo(12f, 18.5f)
                moveTo(5.5f, 12f); lineTo(18.5f, 12f)
            }
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            strokePath(strokeWidth = 2.2f) {
                moveTo(5.5f, 12f); lineTo(18.5f, 12f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            fillPath {
                moveTo(12f, 4.5f); arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 4.5f); close()
                moveTo(12f, 10.4f); arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 10.4f); close()
                moveTo(12f, 16.3f); arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 16.3f); close()
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            fillPath {
                moveTo(6f, 10.4f); arcTo(1.6f, 1.6f, 0f, true, true, 5.99f, 10.4f); close()
                moveTo(12f, 10.4f); arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 10.4f); close()
                moveTo(18f, 10.4f); arcTo(1.6f, 1.6f, 0f, true, true, 17.99f, 10.4f); close()
            }
        }
    }

    val Home: ImageVector by lazy {
        icon("Home") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 11f); lineTo(12f, 4.2f); lineTo(20f, 11f)
                moveTo(6f, 9.8f); lineTo(6f, 19.5f); lineTo(18f, 19.5f); lineTo(18f, 9.8f)
                moveTo(10f, 19.5f); lineTo(10f, 14f); lineTo(14f, 14f); lineTo(14f, 19.5f)
            }
        }
    }

    val Video: ImageVector by lazy {
        icon("Video") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 6.5f); lineTo(20f, 6.5f); lineTo(20f, 17.5f); lineTo(4f, 17.5f); close()
            }
            fillPath {
                moveTo(10.2f, 9.3f); lineTo(15.2f, 12f); lineTo(10.2f, 14.7f); close()
            }
        }
    }

    val Audio: ImageVector by lazy {
        icon("Audio") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(10f, 17.5f); lineTo(10f, 6f); lineTo(18f, 4.5f); lineTo(18f, 15.5f)
                moveTo(10f, 17.5f); arcTo(2.4f, 2.4f, 0f, true, true, 5.2f, 17.5f); arcTo(2.4f, 2.4f, 0f, true, true, 10f, 17.5f)
                moveTo(18f, 15.5f); arcTo(2.4f, 2.4f, 0f, true, true, 13.2f, 15.5f); arcTo(2.4f, 2.4f, 0f, true, true, 18f, 15.5f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(3.5f, 7.5f); lineTo(9.5f, 7.5f); lineTo(11.5f, 9.5f); lineTo(20.5f, 9.5f)
                lineTo(20.5f, 18.5f); lineTo(3.5f, 18.5f); close()
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.2f, 12f); arcTo(7.8f, 7.8f, 0f, true, false, 12f, 4.2f)
                moveTo(4.2f, 7.2f); lineTo(4.2f, 12f); lineTo(8.5f, 12f)
                moveTo(12f, 8f); lineTo(12f, 12.2f); lineTo(15f, 14f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(11f, 4.5f); arcTo(6.5f, 6.5f, 0f, true, true, 10.99f, 4.5f); close()
                moveTo(15.8f, 15.8f); lineTo(20f, 20f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        icon("Bell") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(12f, 4f); lineTo(12f, 5.2f)
                moveTo(6.8f, 10.5f); arcTo(5.2f, 5.2f, 0f, true, true, 17.2f, 10.5f)
                lineTo(17.2f, 14.8f); lineTo(19f, 17f); lineTo(5f, 17f); lineTo(6.8f, 14.8f); close()
                moveTo(10f, 19.2f); arcTo(2.2f, 2.2f, 0f, false, false, 14f, 19.2f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            strokePath(strokeWidth = 1.8f) {
                moveTo(12f, 8.8f); arcTo(3.2f, 3.2f, 0f, true, true, 11.99f, 8.8f); close()
                moveTo(12f, 3.5f); lineTo(13.2f, 5.8f); lineTo(15.8f, 5.5f); lineTo(16.6f, 8f)
                lineTo(19.2f, 8.8f); lineTo(18.6f, 11.4f); lineTo(20.2f, 13.5f); lineTo(18.2f, 15.5f)
                lineTo(18.4f, 18.2f); lineTo(15.6f, 18.5f); lineTo(14f, 20.5f); lineTo(11.6f, 19.4f)
                lineTo(9.2f, 20.3f); lineTo(7.8f, 18.2f); lineTo(5.2f, 17.6f); lineTo(5.5f, 15f)
                lineTo(3.8f, 13f); lineTo(5.4f, 10.8f); lineTo(5.2f, 8.2f); lineTo(7.8f, 7.6f)
                lineTo(9.2f, 5.5f); lineTo(11.2f, 5.9f); close()
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(12f, 5f); arcTo(3.4f, 3.4f, 0f, true, true, 11.99f, 5f); close()
                moveTo(5.5f, 19.5f); arcTo(6.5f, 5.5f, 0f, false, true, 18.5f, 19.5f)
            }
        }
    }

    val Speed: ImageVector by lazy {
        icon("Speed") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 16.5f); arcTo(8f, 8f, 0f, true, true, 19.5f, 16.5f)
                moveTo(12f, 14f); lineTo(16.2f, 9.5f)
                moveTo(12f, 14f); arcTo(1.2f, 1.2f, 0f, true, true, 11.99f, 14f)
            }
        }
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(13.2f, 3.5f); lineTo(6f, 13f); lineTo(11.8f, 13f); lineTo(10.8f, 20.5f)
                lineTo(18f, 11f); lineTo(12.2f, 11f); close()
            }
        }
    }

    val VolumeUp: ImageVector by lazy {
        icon("VolumeUp") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 9.5f); lineTo(8.5f, 9.5f); lineTo(13f, 5.5f); lineTo(13f, 18.5f); lineTo(8.5f, 14.5f); lineTo(4.5f, 14.5f); close()
                moveTo(16.2f, 9.2f); arcTo(4.2f, 4.2f, 0f, false, true, 16.2f, 14.8f)
                moveTo(18.6f, 6.8f); arcTo(7.4f, 7.4f, 0f, false, true, 18.6f, 17.2f)
            }
        }
    }

    val Subtitles: ImageVector by lazy {
        icon("Subtitles") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(3.5f, 5.8f); lineTo(20.5f, 5.8f); lineTo(20.5f, 18.2f); lineTo(3.5f, 18.2f); close()
                moveTo(7f, 12.2f); lineTo(12.5f, 12.2f)
                moveTo(14.8f, 12.2f); lineTo(17f, 12.2f)
                moveTo(7f, 15.2f); lineTo(9.5f, 15.2f)
                moveTo(11.8f, 15.2f); lineTo(17f, 15.2f)
            }
        }
    }

    val AspectRatio: ImageVector by lazy {
        icon("AspectRatio") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 9f); lineTo(4.5f, 5.5f); lineTo(8.5f, 5.5f)
                moveTo(15.5f, 5.5f); lineTo(19.5f, 5.5f); lineTo(19.5f, 9f)
                moveTo(19.5f, 15f); lineTo(19.5f, 18.5f); lineTo(15.5f, 18.5f)
                moveTo(8.5f, 18.5f); lineTo(4.5f, 18.5f); lineTo(4.5f, 15f)
            }
        }
    }

    val Rotate: ImageVector by lazy {
        icon("Rotate") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(19f, 9.5f); arcTo(7.3f, 7.3f, 0f, true, false, 18.5f, 15f)
                moveTo(19.2f, 5f); lineTo(19.2f, 9.8f); lineTo(14.5f, 9.8f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6.2f, 11f); lineTo(17.8f, 11f); lineTo(17.8f, 19.5f); lineTo(6.2f, 19.5f); close()
                moveTo(8.5f, 11f); lineTo(8.5f, 7.8f); arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 7.8f); lineTo(15.5f, 11f)
                moveTo(12f, 14.5f); lineTo(12f, 16.5f)
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        icon("LockOpen") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6.2f, 11f); lineTo(17.8f, 11f); lineTo(17.8f, 19.5f); lineTo(6.2f, 19.5f); close()
                moveTo(8.5f, 11f); lineTo(8.5f, 7.8f); arcTo(3.5f, 3.5f, 0f, false, true, 15.2f, 6.2f)
                moveTo(12f, 14.5f); lineTo(12f, 16.5f)
            }
        }
    }

    val Pip: ImageVector by lazy {
        icon("Pip") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(3.8f, 5.5f); lineTo(20.2f, 5.5f); lineTo(20.2f, 18.5f); lineTo(3.8f, 18.5f); close()
                moveTo(12f, 11.5f); lineTo(18f, 11.5f); lineTo(18f, 16f); lineTo(12f, 16f); close()
            }
        }
    }

    val Timer: ImageVector by lazy {
        icon("Timer") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(9.5f, 3.5f); lineTo(14.5f, 3.5f)
                moveTo(12f, 6.2f); arcTo(7.2f, 7.2f, 0f, true, true, 11.99f, 6.2f); close()
                moveTo(12f, 9.5f); lineTo(12f, 13.4f); lineTo(15f, 15f)
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(12f, 4f); arcTo(8f, 8f, 0f, true, true, 11.99f, 4f); close()
                moveTo(12f, 11f); lineTo(12f, 16.2f)
                moveTo(12f, 8f); lineTo(12f, 8.2f)
            }
        }
    }

    val Queue: ImageVector by lazy {
        icon("Queue") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 7f); lineTo(15.5f, 7f)
                moveTo(4.5f, 12f); lineTo(15.5f, 12f)
                moveTo(4.5f, 17f); lineTo(11.5f, 17f)
            }
            fillPath {
                moveTo(15.5f, 14f); lineTo(20f, 16.8f); lineTo(15.5f, 19.6f); close()
            }
        }
    }

    val Delay: ImageVector by lazy {
        icon("Delay") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 12f); lineTo(19.5f, 12f)
                moveTo(8f, 8.5f); lineTo(4.5f, 12f); lineTo(8f, 15.5f)
                moveTo(16f, 8.5f); lineTo(19.5f, 12f); lineTo(16f, 15.5f)
            }
        }
    }

    val FileOpen: ImageVector by lazy {
        icon("FileOpen") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6f, 4f); lineTo(14f, 4f); lineTo(18f, 8f); lineTo(18f, 20f); lineTo(6f, 20f); close()
                moveTo(14f, 4f); lineTo(14f, 8f); lineTo(18f, 8f)
                moveTo(9.5f, 13.5f); lineTo(14.5f, 13.5f)
                moveTo(12f, 11f); lineTo(12f, 16f)
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(17.5f, 6f); arcTo(2.1f, 2.1f, 0f, true, true, 17.49f, 6f)
                moveTo(6.5f, 12f); arcTo(2.1f, 2.1f, 0f, true, true, 6.49f, 12f)
                moveTo(17.5f, 18f); arcTo(2.1f, 2.1f, 0f, true, true, 17.49f, 18f)
                moveTo(8.5f, 11f); lineTo(15.5f, 7f)
                moveTo(8.5f, 13f); lineTo(15.5f, 17f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
                moveTo(9.2f, 6.5f); lineTo(9.2f, 4.2f); lineTo(14.8f, 4.2f); lineTo(14.8f, 6.5f)
                moveTo(6.8f, 6.5f); lineTo(7.8f, 19.5f); lineTo(16.2f, 19.5f); lineTo(17.2f, 6.5f)
                moveTo(10.2f, 10.5f); lineTo(10.5f, 16f)
                moveTo(13.8f, 10.5f); lineTo(13.5f, 16f)
            }
        }
    }

    val Sort: ImageVector by lazy {
        icon("Sort") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(7.5f, 5f); lineTo(7.5f, 18.5f)
                moveTo(4.5f, 15.5f); lineTo(7.5f, 18.5f); lineTo(10.5f, 15.5f)
                moveTo(16.5f, 19f); lineTo(16.5f, 5.5f)
                moveTo(13.5f, 8.5f); lineTo(16.5f, 5.5f); lineTo(19.5f, 8.5f)
            }
        }
    }

    val Funnel: ImageVector by lazy {
        icon("Funnel") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(14f, 12.5f); lineTo(14f, 19f)
                lineTo(10f, 21f); lineTo(10f, 12.5f); close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(19.2f, 12f); arcTo(7.2f, 7.2f, 0f, true, true, 16.8f, 6.7f)
                moveTo(19.2f, 4.5f); lineTo(19.2f, 9f); lineTo(14.8f, 9f)
            }
        }
    }

    val Link: ImageVector by lazy {
        icon("Link") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(9.5f, 14.5f); lineTo(14.5f, 9.5f)
                moveTo(11f, 7f); lineTo(13.2f, 4.8f); arcTo(3.5f, 3.5f, 0f, true, true, 18.2f, 9.8f); lineTo(16f, 12f)
                moveTo(13f, 17f); lineTo(10.8f, 19.2f); arcTo(3.5f, 3.5f, 0f, true, true, 5.8f, 14.2f); lineTo(8f, 12f)
            }
        }
    }

    val Reset: ImageVector by lazy {
        icon("Reset") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(5f, 12f); arcTo(7f, 7f, 0f, true, false, 7.2f, 6.8f)
                moveTo(4.5f, 4.8f); lineTo(4.5f, 9.2f); lineTo(9f, 9.2f)
            }
        }
    }

    val Brightness: ImageVector by lazy {
        icon("Brightness") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(12f, 8.2f); arcTo(3.8f, 3.8f, 0f, true, true, 11.99f, 8.2f); close()
                moveTo(12f, 3.5f); lineTo(12f, 5.2f)
                moveTo(12f, 18.8f); lineTo(12f, 20.5f)
                moveTo(3.5f, 12f); lineTo(5.2f, 12f)
                moveTo(18.8f, 12f); lineTo(20.5f, 12f)
                moveTo(6f, 6f); lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f); lineTo(6f, 18f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 8f); lineTo(7.8f, 8f); lineTo(9.4f, 5.8f); lineTo(14.6f, 5.8f); lineTo(16.2f, 8f); lineTo(20f, 8f)
                lineTo(20f, 18.2f); lineTo(4f, 18.2f); close()
                moveTo(12f, 10.2f); arcTo(2.9f, 2.9f, 0f, true, true, 11.99f, 10.2f); close()
            }
        }
    }

    val TextStyle: ImageVector by lazy {
        icon("TextStyle") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(5.5f, 6.2f); lineTo(18.5f, 6.2f)
                moveTo(12f, 6.2f); lineTo(12f, 18.5f)
                moveTo(9f, 18.5f); lineTo(15f, 18.5f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 10.5f); lineTo(4.5f, 8.5f); lineTo(19f, 8.5f)
                moveTo(16f, 5.5f); lineTo(19.2f, 8.5f); lineTo(16f, 11.5f)
                moveTo(19.5f, 13.5f); lineTo(19.5f, 15.5f); lineTo(5f, 15.5f)
                moveTo(8f, 12.5f); lineTo(4.8f, 15.5f); lineTo(8f, 18.5f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6.5f, 4.5f); lineTo(17.5f, 4.5f); lineTo(17.5f, 19.5f); lineTo(12f, 15.8f); lineTo(6.5f, 19.5f); close()
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        icon("BookmarkFilled") {
            fillPath {
                moveTo(6.5f, 4.5f); lineTo(17.5f, 4.5f); lineTo(17.5f, 19.5f); lineTo(12f, 15.8f); lineTo(6.5f, 19.5f); close()
            }
        }
    }

    val Chapters: ImageVector by lazy {
        icon("Chapters") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(9f, 7f); lineTo(19.5f, 7f)
                moveTo(9f, 12f); lineTo(19.5f, 12f)
                moveTo(9f, 17f); lineTo(19.5f, 17f)
            }
            fillPath {
                moveTo(5.2f, 5.8f); arcTo(1.2f, 1.2f, 0f, true, true, 5.19f, 5.8f); close()
                moveTo(5.2f, 10.8f); arcTo(1.2f, 1.2f, 0f, true, true, 5.19f, 10.8f); close()
                moveTo(5.2f, 15.8f); arcTo(1.2f, 1.2f, 0f, true, true, 5.19f, 15.8f); close()
            }
        }
    }

    val Replay: ImageVector by lazy {
        icon("Replay") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(12f, 5f); arcTo(7f, 7f, 0f, true, true, 5f, 12f)
                moveTo(5f, 7.5f); lineTo(5f, 12f); lineTo(9.5f, 12f)
            }
        }
    }

    val StepForward: ImageVector by lazy {
        icon("StepForward") {
            fillPath {
                moveTo(6.5f, 6.5f); lineTo(14.5f, 12f); lineTo(6.5f, 17.5f); close()
            }
            strokePath(strokeWidth = 2.0f) {
                moveTo(17f, 6.5f); lineTo(17f, 17.5f)
            }
        }
    }

    val Cloud: ImageVector by lazy {
        icon("Cloud") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6.5f, 18f)
                lineTo(17.5f, 18f)
                curveTo(19.7f, 18f, 21.2f, 16.4f, 21.2f, 14.3f)
                curveTo(21.2f, 12.4f, 19.9f, 10.9f, 18.1f, 10.6f)
                curveTo(17.7f, 7.6f, 15.2f, 5.5f, 12.2f, 5.5f)
                curveTo(9.1f, 5.5f, 6.6f, 7.8f, 6.3f, 10.8f)
                curveTo(4.3f, 11.1f, 2.8f, 12.7f, 2.8f, 14.7f)
                curveTo(2.8f, 16.6f, 4.4f, 18f, 6.5f, 18f)
                close()
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(12f, 4.5f); lineTo(12f, 15f)
                moveTo(7.5f, 10.8f); lineTo(12f, 15.3f); lineTo(16.5f, 10.8f)
                moveTo(5f, 19f); lineTo(19f, 19f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4.5f, 19.5f); lineTo(8.5f, 18.6f); lineTo(18.7f, 8.4f)
                curveTo(19.3f, 7.8f, 19.3f, 6.8f, 18.7f, 6.2f)
                lineTo(17.8f, 5.3f)
                curveTo(17.2f, 4.7f, 16.2f, 4.7f, 15.6f, 5.3f)
                lineTo(5.4f, 15.5f); close()
                moveTo(13.8f, 7.1f); lineTo(16.9f, 10.2f)
            }
        }
    }

    // Media Hub Home icons (v3.2.2): clapperboard Videos, grid/list
    // toggle, TV meta, star rating, right-panel (MENUS) tab.
    val Clapperboard: ImageVector by lazy {
        icon("Clapperboard") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(3.5f, 10.5f); lineTo(20.5f, 10.5f); lineTo(20.5f, 20f)
                lineTo(3.5f, 20f); close()
                moveTo(3.8f, 10.5f); lineTo(5.2f, 4.8f); lineTo(20.8f, 7.6f)
                lineTo(20.5f, 10.5f)
                moveTo(8.2f, 5.4f); lineTo(9.6f, 10.5f)
                moveTo(13.4f, 6.3f); lineTo(14.8f, 10.5f)
                moveTo(18.4f, 7.2f); lineTo(19.6f, 10.5f)
            }
        }
    }

    val Grid: ImageVector by lazy {
        icon("Grid") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 4f); lineTo(10.5f, 4f); lineTo(10.5f, 10.5f); lineTo(4f, 10.5f); close()
                moveTo(13.5f, 4f); lineTo(20f, 4f); lineTo(20f, 10.5f); lineTo(13.5f, 10.5f); close()
                moveTo(4f, 13.5f); lineTo(10.5f, 13.5f); lineTo(10.5f, 20f); lineTo(4f, 20f); close()
                moveTo(13.5f, 13.5f); lineTo(20f, 13.5f); lineTo(20f, 20f); lineTo(13.5f, 20f); close()
            }
        }
    }

    val List: ImageVector by lazy {
        icon("List") {
            strokePath(strokeWidth = 2.0f) {
                moveTo(9f, 6f); lineTo(20f, 6f)
                moveTo(9f, 12f); lineTo(20f, 12f)
                moveTo(9f, 18f); lineTo(20f, 18f)
                moveTo(4.2f, 6f); lineTo(4.21f, 6f)
                moveTo(4.2f, 12f); lineTo(4.21f, 12f)
                moveTo(4.2f, 18f); lineTo(4.21f, 18f)
            }
        }
    }

    val Tv: ImageVector by lazy {
        icon("Tv") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(3.5f, 7f); lineTo(20.5f, 7f); lineTo(20.5f, 18f)
                lineTo(3.5f, 18f); close()
                moveTo(8.5f, 3.8f); lineTo(12f, 7f); lineTo(15.5f, 3.8f)
            }
        }
    }

    val Star: ImageVector by lazy {
        icon("Star") {
            fillPath {
                moveTo(12f, 3.6f); lineTo(14.6f, 9.1f); lineTo(20.6f, 9.8f)
                lineTo(16.2f, 14f); lineTo(17.5f, 19.9f); lineTo(12f, 16.8f)
                lineTo(6.5f, 19.9f); lineTo(7.8f, 14f); lineTo(3.4f, 9.8f)
                lineTo(9.4f, 9.1f); close()
            }
        }
    }

    val PanelRight: ImageVector by lazy {
        icon("PanelRight") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(15f, 5f); lineTo(15f, 19f)
            }
        }
    }

    /** Crisp outline previous-episode / track icon matching player bottom bar strokes. */
    val PrevTrack: ImageVector by lazy {
        icon("PrevTrack") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(6.2f, 6.2f); lineTo(6.2f, 17.8f)
                moveTo(17.5f, 6.5f); lineTo(9.8f, 12f); lineTo(17.5f, 17.5f); close()
            }
        }
    }

    /** Crisp outline next-episode / track icon matching player bottom bar strokes. */
    val NextTrack: ImageVector by lazy {
        icon("NextTrack") {
            strokePath(strokeWidth = 1.9f) {
                moveTo(17.8f, 6.2f); lineTo(17.8f, 17.8f)
                moveTo(6.5f, 6.5f); lineTo(14.2f, 12f); lineTo(6.5f, 17.5f); close()
            }
        }
    }

    /** Outline circle with checkmark for watched episode badges. */
    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            strokePath(strokeWidth = 1.8f) {
                moveTo(12f, 3.8f); arcTo(8.2f, 8.2f, 0f, true, true, 11.99f, 3.8f); close()
                moveTo(8.3f, 12.2f); lineTo(10.8f, 14.7f); lineTo(15.8f, 9.5f)
            }
        }
    }

    // Filled rounded icons for active Material You navigation rail states.
    val HomeFilled: ImageVector by lazy {
        icon("HomeFilled") {
            fillPath {
                moveTo(12f, 3.8f); lineTo(4f, 10.5f); lineTo(4f, 19.5f)
                curveTo(4f, 20.1f, 4.4f, 20.5f, 5f, 20.5f)
                lineTo(10f, 20.5f); lineTo(10f, 14.5f); lineTo(14f, 14.5f); lineTo(14f, 20.5f)
                lineTo(19f, 20.5f); curveTo(19.6f, 20.5f, 20f, 20.1f, 20f, 19.5f)
                lineTo(20f, 10.5f); close()
            }
        }
    }

    val ClapperboardFilled: ImageVector by lazy {
        icon("ClapperboardFilled") {
            fillPath {
                moveTo(3.5f, 10.2f); lineTo(20.5f, 10.2f); lineTo(20.5f, 19.2f)
                curveTo(20.5f, 19.8f, 20f, 20.3f, 19.4f, 20.3f)
                lineTo(4.6f, 20.3f); curveTo(4f, 20.3f, 3.5f, 19.8f, 3.5f, 19.2f); close()
            }
            strokePath(strokeWidth = 1.9f) {
                moveTo(4f, 9.2f); lineTo(5.3f, 4.8f); lineTo(20.4f, 7.5f); lineTo(20.1f, 9.5f)
            }
        }
    }

    val FolderFilled: ImageVector by lazy {
        icon("FolderFilled") {
            fillPath {
                moveTo(4.5f, 6.5f); lineTo(9.8f, 6.5f); lineTo(11.8f, 8.8f); lineTo(19.5f, 8.8f)
                curveTo(20.3f, 8.8f, 21f, 9.5f, 21f, 10.3f)
                lineTo(21f, 17.5f); curveTo(21f, 18.3f, 20.3f, 19f, 19.5f, 19f)
                lineTo(4.5f, 19f); curveTo(3.7f, 19f, 3f, 18.3f, 3f, 17.5f)
                lineTo(3f, 8f); curveTo(3f, 7.2f, 3.7f, 6.5f, 4.5f, 6.5f); close()
            }
        }
    }

    val CloudFilled: ImageVector by lazy {
        icon("CloudFilled") {
            fillPath {
                moveTo(6.5f, 18.5f); lineTo(17.5f, 18.5f)
                curveTo(19.8f, 18.5f, 21.5f, 16.8f, 21.5f, 14.5f)
                curveTo(21.5f, 12.5f, 20f, 10.8f, 18.1f, 10.5f)
                curveTo(17.7f, 7.5f, 15.2f, 5.2f, 12.2f, 5.2f)
                curveTo(9f, 5.2f, 6.5f, 7.6f, 6.2f, 10.7f)
                curveTo(4.1f, 11.1f, 2.5f, 12.8f, 2.5f, 14.8f)
                curveTo(2.5f, 16.9f, 4.3f, 18.5f, 6.5f, 18.5f); close()
            }
        }
    }
}
