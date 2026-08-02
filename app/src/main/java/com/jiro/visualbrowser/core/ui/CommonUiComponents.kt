package com.jiro.visualbrowser.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * NeonIndigo
 * 目的: アプリ内で使用するテーマのネオンインディゴ色（ハイライト用）を定義します。
 */
val NeonIndigo = Color(0xFF6366F1)

/**
 * NeonPurple
 * 目的: アプリ内で使用するテーマのネオンパープル色（通常モードのプライマリ用）を定義します。
 */
val NeonPurple = Color(0xFF8B5CF6)

/**
 * DeepDarkBlue
 * 目的: アプリ内で使用するテーマのディープダークブルー色（背景用）を定義します。
 */
val DeepDarkBlue = Color(0xFF0F172A)

/**
 * CardDarkBlue
 * 目的: アプリ内で使用するテーマのカード用ダークブルー色を定義します。
 */
val CardDarkBlue = Color(0xFF1E293B)

/**
 * IncognitoBlack
 * 目的: シークレットモード時の極黒色（背景用）を定義します。
 */
val IncognitoBlack = Color(0xFF09090B)

/**
 * IncognitoCard
 * 目的: シークレットモード時のカード用黒色を定義します。
 */
val IncognitoCard = Color(0xFF18181B)

/**
 * NeonPink
 * 目的: シークレットモード時のネオンピンク色（プライマリ用）を定義します。
 */
val NeonPink = Color(0xFFEC4899)

/**
 * CyberCyan
 * 目的: シークレットモード時のネオンシアン色を定義します。
 */
val CyberCyan = Color(0xFF06B6D4)

/**
 * ToggleChip
 *
 * 目的: 設定ハーフシート等で、各種トグル選択状態（チェックあり/なし）をスタイリッシュに表現するチップUIコンポーネントです。
 *
 * @param text 表示するテキスト
 * @param checked 現在選択されているかどうかのフラグ
 * @param onCheckedChange 選択切り替えが発生した際のコールバック
 * @param activeColor 選択状態のアクティブな枠線・背景のハイライト色
 */
@Composable
fun ToggleChip(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    activeColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .border(
                1.dp,
                if (checked) activeColor else Color.Gray.copy(alpha = 0.5f),
                RoundedCornerShape(12.dp)
            )
            .background(if (checked) activeColor.copy(alpha = 0.15f) else Color.Transparent)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = text,
                color = if (checked) Color.White else Color.Gray,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}
