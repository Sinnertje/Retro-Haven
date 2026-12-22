package nl.ourhaven.retrohaven

import android.content.Context

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Markering voor het plaatje dat getoond wordt zolang een hoesje laadt. */
interface LoadingDrawable
