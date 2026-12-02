package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.CardGradientStyle
import com.example.domain.CardNetwork
import com.example.domain.CardType
import com.example.domain.LuhnValidator
import com.example.domain.PaymentCard
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * Realistic ISO/IEC 7810 ID-1 (1.586:1) credit/debit card visual preview with metallic EMV chip,
 * subtle guilloché arc texture, custom Visa/Mastercard/RuPay/Amex badges, and masked-by-default PAN/CVV.
 */
@Composable
fun RealisticCardView(
    card: PaymentCard,
    isRevealed: Boolean,
    revealCountdownSeconds: Int? = null,
    modifier: Modifier = Modifier
) {
    RealisticCardSurface(
        nickname = card.nickname,
        bankName = card.bankName,
        cardholderName = card.cardholderName,
        cardNumber = card.digits,
        expiryMonth = card.expiryMonth,
        expiryYear = card.expiryYear,
        cvv = card.cvv,
        cardType = card.cardType,
        network = card.network,
        gradient = card.gradientStyle,
        isRevealed = isRevealed,
        revealCountdownSeconds = revealCountdownSeconds,
        modifier = modifier
    )
}

@Composable
fun RealisticCardSurface(
    nickname: String,
    bankName: String,
    cardholderName: String,
    cardNumber: String,
    expiryMonth: String,
    expiryYear: String,
    cvv: String,
    cardType: CardType,
    network: CardNetwork,
    gradient: CardGradientStyle,
    isRevealed: Boolean,
    revealCountdownSeconds: Int? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    val startCol = Color(gradient.startColor)
    val midCol = Color(gradient.midColor)
    val endCol = Color(gradient.endColor)
    val shimmerCol = Color(gradient.shimmerColor)

    val displayedNumber = if (isRevealed) {
        LuhnValidator.formatFull(cardNumber, network).ifBlank { "•••• •••• •••• ••••" }
    } else {
        LuhnValidator.formatMasked(cardNumber, network)
    }

    val displayedExpiry = if (expiryMonth.isNotBlank() && expiryYear.isNotBlank()) {
        "${expiryMonth.padStart(2, '0')}/${expiryYear.takeLast(2).padStart(2, '0')}"
    } else {
        "MM/YY"
    }

    val displayedCvv = if (isRevealed) {
        cvv.ifBlank { "•••" }
    } else {
        "•".repeat(network.expectedCvvLength)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .shadow(elevation = 14.dp, shape = shape, clip = false)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(startCol, midCol, endCol),
                    start = Offset(0f, 0f),
                    end = Offset(900f, 650f)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        shimmerCol.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = shape
            )
    ) {
        // Metallic sheen & subtle geometric contour arcs
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(shimmerCol.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.15f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.85f, size.height * 0.15f)
            )
            // Subtle security guilloché arcs
            for (i in 1..4) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.045f),
                    radius = size.width * (0.28f + i * 0.12f),
                    center = Offset(size.width * 0.92f, size.height * 0.88f),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Row: Bank / Nickname + Card Type Badge + Reveal Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bankName.ifBlank { "VAULT CARD" }.uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(
                            letterSpacing = 1.3.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (nickname.isNotBlank() && !nickname.equals(bankName, ignoreCase = true)) {
                        Text(
                            text = nickname,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isRevealed && revealCountdownSeconds != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmeraldAccent.copy(alpha = 0.22f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                EmeraldAccent.copy(alpha = 0.6f)
                            )
                        ) {
                            Text(
                                text = "Hides ${revealCountdownSeconds}s",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp
                                ),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = cardType.displayName.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 0.9.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            ),
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Middle Row: EMV Metallic Chip + NFC Contactless icon + CVV Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EmvMetallicChip()
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.68f),
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(90f)
                    )
                }

                // CVV pill (masked by default)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.34f),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isRevealed) EmeraldAccent.copy(alpha = 0.55f)
                        else Color.White.copy(alpha = 0.14f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!isRevealed) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = "CVV",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = displayedCvv,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp
                            ),
                            color = if (isRevealed) Color.White else Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            // Card Number (Embossed Monospace)
            AnimatedContent(targetState = displayedNumber, label = "card_number_reveal") { numberText ->
                Text(
                    text = numberText,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 1.8.sp
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }

            // Bottom Row: Cardholder + Expiry + Network Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1.3f)) {
                    Text(
                        text = "CARDHOLDER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 0.9.sp
                        ),
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Text(
                        text = cardholderName.ifBlank { "CARDHOLDER NAME" }.uppercase(),
                        style = MaterialTheme.typography.labelLarge.copy(
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "VALID THRU",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp
                        ),
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Text(
                        text = displayedExpiry,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                }

                CardNetworkBadge(network = network)
            }
        }
    }
}

@Composable
private fun EmvMetallicChip() {
    Canvas(modifier = Modifier.size(width = 40.dp, height = 30.dp)) {
        val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFF3DC9B),
                    Color(0xFFD5A94E),
                    Color(0xFFEBD083),
                    Color(0xFFB5862A)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            ),
            size = size,
            cornerRadius = corner
        )
        val lineColor = Color(0xFF5C4212).copy(alpha = 0.55f)
        val stroke = 1.dp.toPx()
        drawRoundRect(
            color = lineColor,
            size = size,
            cornerRadius = corner,
            style = Stroke(width = stroke)
        )
        // EMV contact pad lines
        drawLine(lineColor, Offset(size.width * 0.34f, 0f), Offset(size.width * 0.34f, size.height), stroke)
        drawLine(lineColor, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), stroke)
        drawLine(lineColor, Offset(0f, size.height * 0.36f), Offset(size.width * 0.34f, size.height * 0.36f), stroke)
        drawLine(lineColor, Offset(0f, size.height * 0.66f), Offset(size.width * 0.34f, size.height * 0.66f), stroke)
        drawLine(lineColor, Offset(size.width * 0.66f, size.height * 0.36f), Offset(size.width, size.height * 0.36f), stroke)
        drawLine(lineColor, Offset(size.width * 0.66f, size.height * 0.66f), Offset(size.width, size.height * 0.66f), stroke)
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(size.width * 0.34f, size.height * 0.25f),
            size = Size(size.width * 0.32f, size.height * 0.50f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = Stroke(width = stroke)
        )
    }
}

@Composable
fun CardNetworkBadge(
    network: CardNetwork,
    modifier: Modifier = Modifier
) {
    when (network) {
        CardNetwork.VISA -> {
            Text(
                text = "VISA",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 1.5.sp,
                    fontSize = 20.sp
                ),
                color = Color.White,
                modifier = modifier
            )
        }
        CardNetwork.MASTERCARD -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
            ) {
                Canvas(modifier = Modifier.size(width = 40.dp, height = 24.dp)) {
                    val r = size.height / 2f
                    drawCircle(
                        color = Color(0xFFEB001B),
                        radius = r,
                        center = Offset(r, r)
                    )
                    drawCircle(
                        color = Color(0xFFF79E1B).copy(alpha = 0.9f),
                        radius = r,
                        center = Offset(size.width - r, r)
                    )
                }
            }
        }
        CardNetwork.RUPAY -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier
            ) {
                Text(
                    text = "RuPay",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                        letterSpacing = 0.4.sp
                    ),
                    color = Color.White
                )
                Canvas(modifier = Modifier.size(width = 14.dp, height = 16.dp)) {
                    val orangePath = Path().apply {
                        moveTo(0f, 1f)
                        lineTo(size.width * 0.65f, size.height * 0.5f)
                        lineTo(0f, size.height - 1f)
                        lineTo(size.width * 0.25f, size.height * 0.5f)
                        close()
                    }
                    val greenPath = Path().apply {
                        moveTo(size.width * 0.35f, 1f)
                        lineTo(size.width, size.height * 0.5f)
                        lineTo(size.width * 0.35f, size.height - 1f)
                        lineTo(size.width * 0.6f, size.height * 0.5f)
                        close()
                    }
                    drawPath(orangePath, Color(0xFFFF6F00))
                    drawPath(greenPath, Color(0xFF009A44))
                }
            }
        }
        CardNetwork.AMEX -> {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF2E77BB),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                modifier = modifier
            ) {
                Text(
                    text = "AMEX",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        CardNetwork.OTHER -> {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.White.copy(alpha = 0.16f),
                modifier = modifier
            ) {
                Text(
                    text = "CARD",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
