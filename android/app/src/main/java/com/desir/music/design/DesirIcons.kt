package com.desir.music.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Cohesive 24dp geometric vector icon set built specifically for Desir's music navigation
 * and audio transport controls. Zero generic decorative glyphs.
 */
internal object DesirIcons {
    private fun strokeIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
                pathBuilder = block,
            )
        }.build()

    private fun filledIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = null,
                pathFillType = PathFillType.NonZero,
                pathBuilder = block,
            )
        }.build()

    val Home: ImageVector = strokeIcon("DesirHome") {
        moveTo(4f, 10.5f)
        lineTo(12f, 4f)
        lineTo(20f, 10.5f)
        lineTo(20f, 19.5f)
        lineTo(14.5f, 19.5f)
        lineTo(14.5f, 14f)
        lineTo(9.5f, 14f)
        lineTo(9.5f, 19.5f)
        lineTo(4f, 19.5f)
        close()
    }

    val Search: ImageVector = strokeIcon("DesirSearch") {
        moveTo(11f, 5f)
        arcToRelative(6f, 6f, 0f, true, true, -0.01f, 0f)
        close()
        moveTo(15.5f, 15.5f)
        lineTo(20f, 20f)
    }

    val Library: ImageVector = strokeIcon("DesirLibrary") {
        moveTo(5f, 5f)
        lineTo(5f, 19f)
        moveTo(10f, 5f)
        lineTo(10f, 19f)
        moveTo(14.5f, 6f)
        lineTo(19.5f, 19f)
    }

    val Settings: ImageVector = strokeIcon("DesirSettings") {
        moveTo(4f, 7f)
        lineTo(20f, 7f)
        moveTo(4f, 17f)
        lineTo(20f, 17f)
        moveTo(9f, 4.5f)
        lineTo(9f, 9.5f)
        moveTo(15f, 14.5f)
        lineTo(15f, 19.5f)
    }

    val Play: ImageVector = filledIcon("DesirPlay") {
        moveTo(7.5f, 5.2f)
        lineTo(19.2f, 12f)
        lineTo(7.5f, 18.8f)
        close()
    }

    val Pause: ImageVector = filledIcon("DesirPause") {
        moveTo(6.5f, 5f)
        horizontalLineTo(10.5f)
        verticalLineTo(19f)
        horizontalLineTo(6.5f)
        close()
        moveTo(13.5f, 5f)
        horizontalLineTo(17.5f)
        verticalLineTo(19f)
        horizontalLineTo(13.5f)
        close()
    }

    val SkipNext: ImageVector = filledIcon("DesirSkipNext") {
        moveTo(5.5f, 6f)
        lineTo(15f, 12f)
        lineTo(5.5f, 18f)
        close()
        moveTo(16.5f, 6f)
        horizontalLineTo(18.8f)
        verticalLineTo(18f)
        horizontalLineTo(16.5f)
        close()
    }

    val SkipPrevious: ImageVector = filledIcon("DesirSkipPrevious") {
        moveTo(18.5f, 6f)
        lineTo(9f, 12f)
        lineTo(18.5f, 18f)
        close()
        moveTo(5.2f, 6f)
        horizontalLineTo(7.5f)
        verticalLineTo(18f)
        horizontalLineTo(5.2f)
        close()
    }

    val Repeat: ImageVector = strokeIcon("DesirRepeat") {
        moveTo(17f, 4f)
        lineTo(20f, 7f)
        lineTo(17f, 10f)
        moveTo(4f, 11f)
        verticalLineTo(9f)
        arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
        horizontalLineTo(20f)
        moveTo(7f, 20f)
        lineTo(4f, 17f)
        lineTo(7f, 14f)
        moveTo(20f, 13f)
        verticalLineTo(15f)
        arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
        horizontalLineTo(4f)
    }

    val Shuffle: ImageVector = strokeIcon("DesirShuffle") {
        moveTo(16f, 4f)
        horizontalLineTo(20f)
        verticalLineTo(8f)
        moveTo(4f, 19f)
        lineTo(20f, 4f)
        moveTo(20f, 16f)
        verticalLineTo(20f)
        horizontalLineTo(16f)
        moveTo(14.5f, 14.5f)
        lineTo(20f, 20f)
        moveTo(4f, 5f)
        lineTo(9.5f, 10.5f)
    }

    val Queue: ImageVector = strokeIcon("DesirQueue") {
        moveTo(4f, 7f)
        horizontalLineTo(20f)
        moveTo(4f, 12f)
        horizontalLineTo(20f)
        moveTo(4f, 17f)
        horizontalLineTo(14f)
    }

    val Back: ImageVector = strokeIcon("DesirBack") {
        moveTo(15f, 5f)
        lineTo(8f, 12f)
        lineTo(15f, 19f)
    }

    val ChevronDown: ImageVector = strokeIcon("DesirChevronDown") {
        moveTo(6f, 9.5f)
        lineTo(12f, 15.5f)
        lineTo(18f, 9.5f)
    }

    val MoveUp: ImageVector = strokeIcon("DesirMoveUp") {
        moveTo(7f, 14f)
        lineTo(12f, 9f)
        lineTo(17f, 14f)
    }

    val MoveDown: ImageVector = strokeIcon("DesirMoveDown") {
        moveTo(7f, 10f)
        lineTo(12f, 15f)
        lineTo(17f, 10f)
    }

    val Close: ImageVector = strokeIcon("DesirClose") {
        moveTo(6.5f, 6.5f)
        lineTo(17.5f, 17.5f)
        moveTo(17.5f, 6.5f)
        lineTo(6.5f, 17.5f)
    }

    val ExternalLink: ImageVector = strokeIcon("DesirExternalLink") {
        moveTo(14f, 5f)
        horizontalLineTo(19f)
        verticalLineTo(10f)
        moveTo(10f, 14f)
        lineTo(19f, 5f)
        moveTo(19f, 14f)
        verticalLineTo(18f)
        arcToRelative(1f, 1f, 0f, false, true, -1f, 1f)
        horizontalLineTo(6f)
        arcToRelative(1f, 1f, 0f, false, true, -1f, -1f)
        verticalLineTo(6f)
        arcToRelative(1f, 1f, 0f, false, true, 1f, -1f)
        horizontalLineTo(10f)
    }

    val FolderAudio: ImageVector = strokeIcon("DesirFolderAudio") {
        moveTo(3.5f, 7f)
        horizontalLineTo(9.5f)
        lineTo(11.5f, 9f)
        horizontalLineTo(20.5f)
        verticalLineTo(18.5f)
        horizontalLineTo(3.5f)
        close()
    }

    val Refresh: ImageVector = strokeIcon("DesirRefresh") {
        moveTo(19.5f, 12f)
        arcToRelative(7.5f, 7.5f, 0f, true, true, -2.2f, -5.3f)
        moveTo(19.5f, 4.5f)
        verticalLineTo(9f)
        horizontalLineTo(15f)
    }
}
