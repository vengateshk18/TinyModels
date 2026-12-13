package com.ai.tinymodels.feature.widget

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ai.tinymodels.R

@Composable
internal fun currentWidgetLayout(): WidgetLayout = WidgetLayout(LocalSize.current.width.value, LocalSize.current.height.value)

@Composable
internal fun WidgetCard(
    layout: WidgetLayout,
    action: Action,
    verticalPadding: Int = layout.padding,
    cornerRadius: Int = 24,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(cornerRadius.dp).clickable(action).padding(horizontal = layout.padding.dp, vertical = verticalPadding.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
internal fun WidgetSymbol(@DrawableRes icon: Int, tint: ColorProvider, size: Int = 19) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = null,
        modifier = GlanceModifier.size(size.dp),
        colorFilter = ColorFilter.tint(tint)
    )
}

@Composable
internal fun WidgetAction(contentDescription: String, showLabel: Boolean) {
    val colors = GlanceTheme.colors
    Box(
        modifier = GlanceModifier.cornerRadius(18.dp).background(colors.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showLabel) {
                Text(contentDescription, style = TextStyle(color = colors.onPrimaryContainer,
                    fontWeight = FontWeight.Bold, fontSize = 11.sp), maxLines = 1)
                Spacer(GlanceModifier.width(4.dp))
            }
            Image(ImageProvider(R.drawable.widget_icon_arrow),
                contentDescription = contentDescription.takeUnless { showLabel },
                modifier = GlanceModifier.size(17.dp),
                colorFilter = ColorFilter.tint(colors.onPrimaryContainer))
        }
    }
}
