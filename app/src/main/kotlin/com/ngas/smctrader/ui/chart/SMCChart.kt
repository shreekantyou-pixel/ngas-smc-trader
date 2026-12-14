package com.ngas.smctrader.ui.chart

import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.dragRotationZoomPan
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawContext
import androidx.compose.ui.graphics.drawscope.drawRect
import androidx.compose.ui.graphics.drawscope.drawText
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.px
import androidx.compose.ui.unit.sp
import com.ngas.smctrader.model.Candle
import com.ngas.smctrader.smc.CHoCH
import com.ngas.smctrader.smc.CISD
import com.ngas.smctrader.smc.FVG
import com.ngas.smctrader.smc.IFVG
import com.ngas.smctrader.smc.OrderBlock
import com.ngas.smctrader.smc.SwingPoint
import com.ngas.smctrader.ui.theme.TradingColors

@Composable
fun SMCChart(
    modifier: Modifier = Modifier,
    candles: List<Candle>,
    fvgs: List<FVG> = emptyList(),
    ifvgs: List<IFVG> = emptyList(),
    chochs: List<CHoCH> = emptyList(),
    cisds: List<CISD> = emptyList(),
    orderBlocks: List<OrderBlock> = emptyList(),
    swingPoints: List<SwingPoint> = emptyList(),
    currentPrice: Double = 0.0,
    showFVG: Boolean = true,
    showOB: Boolean = true,
    showCHoCH: Boolean = true,
    showCISD: Boolean = true,
    showIFVG: Boolean = true,
    showSwingPoints: Boolean = true,
    onPriceClick: ((Double) -> Unit)? = null
) {
    val chartState = remember { ChartState() }
    var scaleX by remember { mutableStateOf(1f) }
    var scaleY by remember { mutableStateOf(1f) }
    var translateX by remember { mutableStateOf(0f) }
    var translateY by remember { mutableStateOf(0f) }

    if (candles.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Text(
                text = "No candle data available",
                color = TradingColors.TextSecondary,
                fontSize = 16.sp
            )
        }
        return
    }

    // Calculate price range
    val (minPrice, maxPrice) = calculatePriceRange(candles, fvgs, orderBlocks)
    val priceRange = maxPrice - minPrice
    val padding = priceRange * 0.05
    val chartMinPrice = minPrice - padding
    val chartMaxPrice = maxPrice + padding

    // Calculate visible range based on scale/translate
    val visibleCandles = calculateVisibleCandles(candles, chartState)

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        val price = chartState.screenYToPrice(offset.y, chartMinPrice, chartMaxPrice)
                        onPriceClick?.invoke(price)
                    }
                )
                dragRotationZoomPan(
                    onZoom = { zoom ->
                        scaleX *= zoom
                        scaleY *= zoom
                        scaleX = scaleX.coerceIn(0.5f, 20f)
                        scaleY = scaleY.coerceIn(0.5f, 20f)
                    },
                    onPan = { offset ->
                        translateX += offset.x
                        translateY += offset.y
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            // Apply transform
            translate(translateX, translateY)
            scale(scaleX, scaleY)

            // Draw grid
            drawGrid(width, height, chartMinPrice, chartMaxPrice)

            // Draw FVG zones (behind candles)
            if (showFVG) {
                drawFVGZones(fvgs, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw IFVG zones
            if (showIFVG) {
                drawIFVGZones(ifvgs, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw Order Blocks
            if (showOB) {
                drawOrderBlocks(orderBlocks, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw CHoCH lines
            if (showCHoCH) {
                drawCHoCHLines(chochs, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw CISD markers
            if (showCISD) {
                drawCISDMarkers(cisds, candles, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw Candlesticks
            drawCandlesticks(visibleCandles, width, height, chartMinPrice, chartMaxPrice)

            // Draw Swing Points
            if (showSwingPoints) {
                drawSwingPoints(swingPoints, candles, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw Current Price Line
            if (currentPrice > 0) {
                drawCurrentPriceLine(currentPrice, width, height, chartMinPrice, chartMaxPrice)
            }

            // Draw Price Scale (Y-axis)
            drawPriceScale(width, height, chartMinPrice, chartMaxPrice)

            // Draw Time Scale (X-axis)
            drawTimeScale(visibleCandles, width, height, chartMinPrice, chartMaxPrice)
        }
    }
}

data class ChartState(
    var viewportStart: Int = 0,
    var viewportEnd: Int = 100,
    var scale: Float = 1f,
    var offsetX: Float = 0f
) {
    fun priceToY(price: Double, minPrice: Double, maxPrice: Double, height: Float): Float {
        val normalized = (price - minPrice) / (maxPrice - minPrice)
        return height * (1 - normalized.toFloat())
    }

    fun xToScreen(index: Int, candleWidth: Float): Float {
        return (index * candleWidth + offsetX) * scale
    }

    fun screenYToPrice(screenY: Float, minPrice: Double, maxPrice: Double, height: Float): Double {
        val normalized = 1 - (screenY / height)
        return minPrice + normalized * (maxPrice - minPrice)
    }
}

private fun calculatePriceRange(
    candles: List<Candle>,
    fvgs: List<FVG>,
    orderBlocks: List<OrderBlock>
): Pair<Double, Double> {
    var minPrice = Double.MAX_VALUE
    var maxPrice = Double.MIN_VALUE

    candles.forEach { candle ->
        minPrice = minOf(minPrice, candle.low)
        maxPrice = maxOf(maxPrice, candle.high)
    }

    fvgs.forEach { fvg ->
        minPrice = minOf(minPrice, fvg.bottom)
        maxPrice = maxOf(maxPrice, fvg.top)
    }

    orderBlocks.forEach { ob ->
        minPrice = minOf(minPrice, ob.bottom)
        maxPrice = maxOf(maxPrice, ob.top)
    }

    return Pair(minPrice, maxPrice)
}

private fun calculateVisibleCandles(candles: List<Candle>, state: ChartState): List<Candle> {
    val start = state.viewportStart.coerceIn(0, candles.size - 1)
    val end = state.viewportEnd.coerceIn(start + 1, candles.size)
    return candles.subList(start, end)
}

private fun DrawScope.drawGrid(width: Float, height: Float, minPrice: Double, maxPrice: Double) {
    val gridColor = TradingColors.GridColor.copy(alpha = 0.3f)
    val priceRange = maxPrice - minPrice
    val horizontalLines = 8
    val verticalLines = 10

    // Horizontal grid lines
    for (i in 0..horizontalLines) {
        val y = (i * height / horizontalLines)
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(0f, y),
            end = androidx.compose.ui.geometry.Offset(width, y),
            strokeWidth = 0.5f
        )

        // Price labels on right
        val price = maxPrice - (i * priceRange / horizontalLines)
        drawText(
            text = String.format("%.2f", price),
            color = TradingColors.TextSecondary,
            fontSize = 10.sp,
            offset = androidx.compose.ui.geometry.Offset(width - 60, y - 6)
        )
    }

    // Vertical grid lines
    for (i in 0..verticalLines) {
        val x = (i * width / verticalLines)
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(x, 0f),
            end = androidx.compose.ui.geometry.Offset(x, height),
            strokeWidth = 0.5f
        )
    }
}

private fun DrawScope.drawCandlesticks(
    candles: List<Candle>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    if (candles.isEmpty()) return

    val candleCount = candles.size
    val candleWidth = (width / candleCount).coerceAtMost(20f).coerceAtLeast(2f)
    val bodyWidth = candleWidth * 0.6f
    val wickWidth = 1f

    candles.forEachIndexed { index, candle ->
        val x = index * candleWidth + candleWidth / 2
        val openY = priceToY(candle.open, minPrice, maxPrice, height)
        val highY = priceToY(candle.high, minPrice, maxPrice, height)
        val lowY = priceToY(candle.low, minPrice, maxPrice, height)
        val closeY = priceToY(candle.close, minPrice, maxPrice, height)

        val isBullish = candle.isBullish
        val candleColor = if (isBullish) TradingColors.BullishGreen else TradingColors.BearishRed
        val bodyTop = minOf(openY, closeY)
        val bodyBottom = maxOf(openY, closeY)
        val bodyHeight = maxOf(bodyBottom - bodyTop, 1f)

        // Draw wick (high-low line)
        drawLine(
            color = candleColor,
            start = androidx.compose.ui.geometry.Offset(x, highY),
            end = androidx.compose.ui.geometry.Offset(x, lowY),
            strokeWidth = wickWidth
        )

        // Draw body
        drawRect(
            color = candleColor,
            topLeft = androidx.compose.ui.geometry.Offset(x - bodyWidth / 2, bodyTop),
            size = androidx.compose.ui.geometry.Size(bodyWidth, bodyHeight)
        )

        // Draw body border for hollow candles (optional)
        if (!isBullish) {
            drawRect(
                color = candleColor,
                topLeft = androidx.compose.ui.geometry.Offset(x - bodyWidth / 2, bodyTop),
                size = androidx.compose.ui.geometry.Size(bodyWidth, bodyHeight),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
            )
        }
    }
}

private fun DrawScope.priceToY(price: Double, minPrice: Double, maxPrice: Double, height: Float): Float {
    val normalized = (price - minPrice) / (maxPrice - minPrice)
    return height * (1 - normalized.toFloat())
}

private fun DrawScope.drawFVGZones(
    fvgs: List<FVG>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    fvgs.filter { !it.isFilled }.forEach { fvg ->
        val topY = priceToY(fvg.top, minPrice, maxPrice, height)
        val bottomY = priceToY(fvg.bottom, minPrice, maxPrice, height)
        val zoneHeight = abs(topY - bottomY)

        val color = when (fvg.type) {
            com.ngas.smctrader.smc.FVGType.BULLISH_FVG -> TradingColors.FVGBullish
            com.ngas.smctrader.smc.FVGType.BEARISH_FVG -> TradingColors.FVGBearish
        }

        val borderColor = when (fvg.type) {
            com.ngas.smctrader.smc.FVGType.BULLISH_FVG -> TradingColors.BullishGreen.copy(alpha = 0.6f)
            com.ngas.smctrader.smc.FVGType.BEARISH_FVG -> TradingColors.BearishRed.copy(alpha = 0.6f)
        }

        // Draw filled zone
        drawRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(topY, bottomY)),
            size = androidx.compose.ui.geometry.Size(width, zoneHeight)
        )

        // Draw dashed border
        drawDashedRect(
            topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(topY, bottomY)),
            size = androidx.compose.ui.geometry.Size(width, zoneHeight),
            color = borderColor,
            strokeWidth = 1f,
            dashIntervals = floatArrayOf(5f, 5f)
        )

        // Label
        drawText(
            text = "${fvg.type.name} FVG",
            color = borderColor,
            fontSize = 10.sp,
            offset = androidx.compose.ui.geometry.Offset(5f, minOf(topY, bottomY) + 15f),
            style = TextStyle(fontWeight = FontWeight.Bold)
        )
    }
}

private fun DrawScope.drawIFVGZones(
    ifvgs: List<IFVG>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    ifvgs.forEach { ifvg ->
        val topY = priceToY(ifvg.top, minPrice, maxPrice, height)
        val bottomY = priceToY(ifvg.bottom, minPrice, maxPrice, height)
        val zoneHeight = abs(topY - bottomY)

        val color = when (ifvg.type) {
            com.ngas.smctrader.smc.IFVGType.BULLISH_IFVG -> TradingColors.FVGBullish.copy(alpha = 0.4f)
            com.ngas.smctrader.smc.IFVGType.BEARISH_IFVG -> TradingColors.FVGBearish.copy(alpha = 0.4f)
        }

        val patternColor = when (ifvg.type) {
            com.ngas.smctrader.smc.IFVGType.BULLISH_IFVG -> TradingColors.BullishGreen.copy(alpha = 0.5f)
            com.ngas.smctrader.smc.IFVGType.BEARISH_IFVG -> TradingColors.BearishRed.copy(alpha = 0.5f)
        }

        // Draw hatched pattern
        drawRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(topY, bottomY)),
            size = androidx.compose.ui.geometry.Size(width, zoneHeight)
        )

        // Draw diagonal hatch lines
        val hatchCount = 10
        for (i in 0..hatchCount) {
            val x = (i * width / hatchCount).toFloat()
            drawLine(
                color = patternColor,
                start = androidx.compose.ui.geometry.Offset(x, minOf(topY, bottomY)),
                end = androidx.compose.ui.geometry.Offset(x + zoneHeight, maxOf(topY, bottomY)),
                strokeWidth = 0.5f
            )
        }

        // Label
        drawText(
            text = "${ifvg.type.name} (Flipped FVG)",
            color = patternColor,
            fontSize = 10.sp,
            offset = androidx.compose.ui.geometry.Offset(5f, minOf(topY, bottomY) + 15f),
            style = TextStyle(fontWeight = FontWeight.Bold)
        )
    }
}

private fun DrawScope.drawOrderBlocks(
    orderBlocks: List<OrderBlock>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    orderBlocks.filter { !it.isMitigated }.forEach { ob ->
        val topY = priceToY(ob.top, minPrice, maxPrice, height)
        val bottomY = priceToY(ob.bottom, minPrice, maxPrice, height)
        val zoneHeight = abs(topY - bottomY)

        val (fillColor, borderColor, alpha) = when {
            ob.type == com.ngas.smctrader.smc.OBType.BULLISH_OB && ob.strength == com.ngas.smctrader.smc.OBStrength.FRESH ->
                TradingColors.OBBullish to TradingColors.BullishGreen to 1.0f
            ob.type == com.ngas.smctrader.smc.OBType.BULLISH_OB && ob.strength == com.ngas.smctrader.smc.OBStrength.TESTED ->
                TradingColors.OBBullish.copy(alpha = 0.6f) to TradingColors.BullishGreen.copy(alpha = 0.7f) to 0.7f
            ob.type == com.ngas.smctrader.smc.OBType.BEARISH_OB && ob.strength == com.ngas.smctrader.smc.OBStrength.FRESH ->
                TradingColors.OBBearish to TradingColors.BearishRed to 1.0f
            ob.type == com.ngas.smctrader.smc.OBType.BEARISH_OB && ob.strength == com.ngas.smctrader.smc.OBStrength.TESTED ->
                TradingColors.OBBearish.copy(alpha = 0.6f) to TradingColors.BearishRed.copy(alpha = 0.7f) to 0.7f
            else -> TradingColors.NeutralGrey.copy(alpha = 0.3f) to TradingColors.NeutralGrey.copy(alpha = 0.5f) to 0.5f
        }

        // Draw filled zone
        drawRect(
            color = fillColor.copy(alpha = alpha),
            topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(topY, bottomY)),
            size = androidx.compose.ui.geometry.Size(width, zoneHeight)
        )

        // Draw border
        drawRect(
            color = borderColor,
            topLeft = androidx.compose.ui.geometry.Offset(0f, minOf(topY, bottomY)),
            size = androidx.compose.ui.geometry.Size(width, zoneHeight),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
        )

        // Label with strength
        val strengthText = when (ob.strength) {
            com.ngas.smctrader.smc.OBStrength.FRESH -> "FRESH"
            com.ngas.smctrader.smc.OBStrength.TESTED -> "TESTED x${ob.testCount}"
            com.ngas.smctrader.smc.OBStrength.MITIGATED -> "MITIGATED"
        }

        drawText(
            text = "${ob.type.name} $strengthText",
            color = borderColor,
            fontSize = 10.sp,
            offset = androidx.compose.ui.geometry.Offset(5f, minOf(topY, bottomY) + 15f),
            style = TextStyle(fontWeight = FontWeight.Bold)
        )

        // Mid line
        val midY = priceToY(ob.midPrice, minPrice, maxPrice, height)
        drawLine(
            color = borderColor.copy(alpha = 0.5f),
            start = androidx.compose.ui.geometry.Offset(0f, midY),
            end = androidx.compose.ui.geometry.Offset(width, midY),
            strokeWidth = 1f,
            pathEffect = androidx.compose.ui.graphics.PathEffect.makeDashPathEffect(floatArrayOf(5f, 5f), 0f)
        )
    }
}

private fun DrawScope.drawCHoCHLines(
    chochs: List<CHoCH>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    chochs.forEach { choch ->
        val y = priceToY(choch.price, minPrice, maxPrice, height)
        val color = when (choch.type) {
            com.ngas.smctrader.smc.CHoCHType.BULLISH_CHOCH -> TradingColors.CHoCHGreen
            com.ngas.smctrader.smc.CHoCHType.BEARISH_CHOCH -> TradingColors.CHoCHRed
        }

        // Draw dashed horizontal line
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(0f, y),
            end = androidx.compose.ui.geometry.Offset(width, y),
            strokeWidth = 2f,
            pathEffect = androidx.compose.ui.graphics.PathEffect.makeDashPathEffect(floatArrayOf(10f, 5f), 0f)
        )

        // Label
        drawText(
            text = "${choch.type.name} @ ${String.format("%.2f", choch.price)}",
            color = color,
            fontSize = 11.sp,
            offset = androidx.compose.ui.geometry.Offset(width - 180, y - 10),
            style = TextStyle(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        )
    }
}

private fun DrawScope.drawCISDMarkers(
    cisds: List<CISD>,
    candles: List<Candle>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    cisds.forEach { cisd ->
        if (cisd.candleIndex < candles.size) {
            val candle = candles[cisd.candleIndex]
            val x = (cisd.candleIndex * width / candles.size).toFloat()
            val y = priceToY(cisd.triggerPrice, minPrice, maxPrice, height)

            val color = when (cisd.type) {
                com.ngas.smctrader.smc.CISDType.BULLISH_CISD -> TradingColors.CISDGreen
                com.ngas.smctrader.smc.CISDType.BEARISH_CISD -> TradingColors.CISDRed
            }

            val arrowSize = 12f
            val path = Path()

            if (cisd.type == com.ngas.smctrader.smc.CISDType.BULLISH_CISD) {
                // Up arrow
                path.moveTo(x, y + arrowSize)
                path.lineTo(x - arrowSize / 2, y)
                path.lineTo(x + arrowSize / 2, y)
                path.close()
            } else {
                // Down arrow
                path.moveTo(x, y - arrowSize)
                path.lineTo(x - arrowSize / 2, y)
                path.lineTo(x + arrowSize / 2, y)
                path.close()
            }

            drawPath(
                path = path,
                color = color,
                style = androidx.compose.ui.graphics.drawscope.Fill
            )

            // Label
            drawText(
                text = "${cisd.type.name}",
                color = color,
                fontSize = 9.sp,
                offset = androidx.compose.ui.geometry.Offset(x - 30, if (cisd.type == com.ngas.smctrader.smc.CISDType.BULLISH_CISD) y + 20 else y - 30),
                style = TextStyle(fontWeight = FontWeight.Bold)
            )
        }
    }
}

private fun DrawScope.drawSwingPoints(
    swingPoints: List<SwingPoint>,
    candles: List<Candle>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    swingPoints.forEach { swing ->
        if (swing.index < candles.size) {
            val candle = candles[swing.index]
            val x = (swing.index * width / candles.size).toFloat()
            val y = priceToY(swing.price, minPrice, maxPrice, height)

            val color = when (swing.type) {
                com.ngas.smctrader.smc.SwingType.HIGH -> TradingColors.BearishRed
                com.ngas.smctrader.smc.SwingType.LOW -> TradingColors.BullishGreen
            }

            val dotSize = 8f
            drawCircle(
                color = color,
                center = androidx.compose.ui.geometry.Offset(x, y),
                radius = dotSize
            )

            // Label
            drawText(
                text = swing.type.name,
                color = color,
                fontSize = 8.sp,
                offset = androidx.compose.ui.geometry.Offset(x - 10, if (swing.type == com.ngas.smctrader.smc.SwingType.HIGH) y - 20 else y + 10)
            )
        }
    }
}

private fun DrawScope.drawCurrentPriceLine(
    currentPrice: Double,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    val y = priceToY(currentPrice, minPrice, maxPrice, height)

    drawLine(
        color = Color.Yellow.copy(alpha = 0.8f),
        start = androidx.compose.ui.geometry.Offset(0f, y),
        end = androidx.compose.ui.geometry.Offset(width, y),
        strokeWidth = 1f,
        pathEffect = androidx.compose.ui.graphics.PathEffect.makeDashPathEffect(floatArrayOf(5f, 5f), 0f)
    )

    // Price label
    drawText(
        text = String.format("%.2f", currentPrice),
        color = Color.Yellow,
        fontSize = 12.sp,
        offset = androidx.compose.ui.geometry.Offset(width - 80, y - 15),
        style = TextStyle(fontWeight = FontWeight.Bold)
    )
}

private fun DrawScope.drawPriceScale(width: Float, height: Float, minPrice: Double, maxPrice: Double) {
    // Right side price scale already drawn in grid
}

private fun DrawScope.drawTimeScale(
    candles: List<Candle>,
    width: Float,
    height: Float,
    minPrice: Double,
    maxPrice: Double
) {
    if (candles.isEmpty()) return

    val labelCount = 6
    val step = maxOf(1, candles.size / labelCount)

    for (i in 0 until candles.size step step) {
        val candle = candles[i]
        val x = (i * width / candles.size).toFloat()
        val date = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(candle.timestamp))

        drawText(
            text = date,
            color = TradingColors.TextSecondary,
            fontSize = 9.sp,
            offset = androidx.compose.ui.geometry.Offset(x - 20, height - 20)
        )
    }
}

// Helper functions for drawing
private fun DrawScope.drawDashedRect(
    topLeft: androidx.compose.ui.geometry.Offset,
    size: androidx.compose.ui.geometry.Size,
    color: Color,
    strokeWidth: Float,
    dashIntervals: FloatArray
) {
    val path = Path().apply {
        addRect(
            androidx.compose.ui.geometry.Rect(
                topLeft.x,
                topLeft.y,
                topLeft.x + size.width,
                topLeft.y + size.height
            )
        )
    }

    drawPath(
        path = path,
        color = color,
        style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = strokeWidth,
            pathEffect = androidx.compose.ui.graphics.PathEffect.makeDashPathEffect(dashIntervals, 0f)
        )
    )
}

private fun DrawScope.drawCircle(
    color: Color,
    center: androidx.compose.ui.geometry.Offset,
    radius: Float
) {
    drawCircle(color, center, radius)
}