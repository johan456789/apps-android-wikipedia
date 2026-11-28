package org.wikipedia.compose.components

import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wikipedia.compose.extensions.shimmerEffect
import org.wikipedia.compose.theme.BaseTheme
import org.wikipedia.compose.theme.WikipediaTheme
import org.wikipedia.compose.theme.shimmerColors
import org.wikipedia.theme.Theme

/**
 * Skeleton in the shape of an article's lead section: a full-bleed lead image
 * block followed by the title and a block of paragraph lines. Used as a
 * placeholder while a deep-linked article is loading over an already-visible
 * previous page.
 */
@Composable
fun ArticleSkeletonLoader(
    modifier: Modifier = Modifier,
    shimmerColors: List<Color> = WikipediaTheme.colors.shimmerColors(),
    transition: InfiniteTransition = rememberInfiniteTransition(label = "articleSkeleton")
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WikipediaTheme.colors.paperColor)
    ) {
        // Lead image placeholder. Most articles have one, rendered edge-to-edge
        // above the title, so this block matches the layout they will swap into.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .shimmerEffect(
                    shimmerColors = shimmerColors,
                    heightMultiplier = 0f,
                    transition = transition
                )
        )

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SkeletonBar(fill = 0.9f, height = 24.dp, cornerRadius = 6.dp, shimmerColors = shimmerColors, transition = transition)
            SkeletonBar(fill = 0.6f, height = 24.dp, cornerRadius = 6.dp, shimmerColors = shimmerColors, transition = transition)

            Spacer(modifier = Modifier.height(10.dp))

            SkeletonBar(fill = 1f, height = 14.dp, shimmerColors = shimmerColors, transition = transition)
            SkeletonBar(fill = 1f, height = 14.dp, shimmerColors = shimmerColors, transition = transition)
            SkeletonBar(fill = 0.92f, height = 14.dp, shimmerColors = shimmerColors, transition = transition)
            SkeletonBar(fill = 1f, height = 14.dp, shimmerColors = shimmerColors, transition = transition)
            SkeletonBar(fill = 0.68f, height = 14.dp, shimmerColors = shimmerColors, transition = transition)
        }
    }
}

@Composable
private fun SkeletonBar(
    fill: Float,
    height: Dp,
    cornerRadius: Dp = 4.dp,
    shimmerColors: List<Color>,
    transition: InfiniteTransition
) {
    Box(
        modifier = Modifier
            .fillMaxWidth(fill)
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .shimmerEffect(
                shimmerColors = shimmerColors,
                heightMultiplier = 0f,
                transition = transition
            )
    )
}

@Preview(showBackground = true)
@Composable
private fun ArticleSkeletonLoaderPreview() {
    BaseTheme(
        currentTheme = Theme.DARK
    ) {
        ArticleSkeletonLoader()
    }
}
