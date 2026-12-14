// Généré par profile-private/design/gen.mjs depuis tokens.json (SceneView Studio Design System v2). Ne pas éditer à la main.
package io.github.sceneview.demo.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Police système (Roboto). Les styles n'ont pas de fontFamily : le thème Material les porte tels quels. */
object DesignTokens {
    object Light {
        val page = Color(0xFFFFFFFF)
        val surface = Color(0xFFF1F3F5)
        val surfaceRaised = Color(0xFFE9ECEF)
        val sheet = Color(0xFFFFFFFF)
        val text = Color(0xFF1A1A2E)
        val textDim = Color(0xFF3D4654)
        val textFaint = Color(0xFF5C6370)
        val outline = Color(0xFF6B7587)
        val hairline = Color(0xFFD6DAE0)
        val primary = Color(0xFF1346D1)
        val onPrimary = Color(0xFFFFFFFF)
        val accent = Color(0xFF1346D1)
        val inverse = Color(0xFF1A1A2E)
        val onInverse = Color(0xFFFFFFFF)
        val success = Color(0xFF166534)
        val warning = Color(0xFF805400)
        val danger = Color(0xFFBA1A1A)
        val onDanger = Color(0xFFFFFFFF)
        val dangerContainer = Color(0xFFFFDAD6)
        val onDangerContainer = Color(0xFF410002)
        val recording = Color(0xFFB3261E)
        val onRecording = Color(0xFFFFFFFF)
        val stage = Color(0xFF0B0F16)
        val sceneGlass = Color(0xE6FFFFFF)
        val sceneEdge = Color(0xFF6B7587)
        val onScene = Color(0xFF1A1A2E)
        val onSceneDim = Color(0xFF3D4654)
        val arScrim = Color(0xE0000000)
        val onAr = Color(0xFFFFFFFF)
        val onArDim = Color(0xB8FFFFFF)
        val arAccent = Color(0xFFA4C1FF)
        val arSuccess = Color(0xFF56D364)
        val scrim = Color(0x99000000)
        val arWarning = Color(0xFFF59E0B)
        val brandSceneview = Color(0xFF1346D1)
        val brandSceneviewText = Color(0xFF1346D1)
        val brandArmv = Color(0xFFB86A3C)
        val brandArmvText = Color(0xFF94522A)
        val brandWif = Color(0xFFC64220)
        val brandWifText = Color(0xFFA8361A)
        val brandShopify = Color(0xFF0B6E41)
        val brandShopifyText = Color(0xFF0B6E41)
    }
    object Dark {
        val page = Color(0xFF0D1117)
        val surface = Color(0xFF1B212D)
        val surfaceRaised = Color(0xFF2C3546)
        val sheet = Color(0xFF1B212D)
        val text = Color(0xFFF3F4F6)
        val textDim = Color(0xFFA4ABB7)
        val textFaint = Color(0xFF8B95A6)
        val outline = Color(0xFF8B95A6)
        val hairline = Color(0xFF46516A)
        val primary = Color(0xFF7D9BFF)
        val onPrimary = Color(0xFF0D1117)
        val accent = Color(0xFF7D9BFF)
        val inverse = Color(0xFFF3F4F6)
        val onInverse = Color(0xFF0D1117)
        val success = Color(0xFF56D364)
        val warning = Color(0xFFF59E0B)
        val danger = Color(0xFFFFB4AB)
        val onDanger = Color(0xFF690005)
        val dangerContainer = Color(0xFF93000A)
        val onDangerContainer = Color(0xFFFFDAD6)
        val recording = Color(0xFFB3261E)
        val onRecording = Color(0xFFFFFFFF)
        val stage = Color(0xFF0B0F16)
        val sceneGlass = Color(0xD610141C)
        val sceneEdge = Color(0xFF8B95A6)
        val onScene = Color(0xFFFFFFFF)
        val onSceneDim = Color(0xFFC9D0DC)
        val arScrim = Color(0xE0000000)
        val onAr = Color(0xFFFFFFFF)
        val onArDim = Color(0xB8FFFFFF)
        val arAccent = Color(0xFFA4C1FF)
        val arSuccess = Color(0xFF56D364)
        val scrim = Color(0x99000000)
        val arWarning = Color(0xFFF59E0B)
        val brandSceneview = Color(0xFF7D9BFF)
        val brandSceneviewText = Color(0xFF7D9BFF)
        val brandArmv = Color(0xFFD98E5F)
        val brandArmvText = Color(0xFFD98E5F)
        val brandWif = Color(0xFFE5714F)
        val brandWifText = Color(0xFFE5714F)
        val brandShopify = Color(0xFF3FBF85)
        val brandShopifyText = Color(0xFF3FBF85)
    }
    object Space {
        val space4 = 4.dp
        val space8 = 8.dp
        val space12 = 12.dp
        val space16 = 16.dp
        val space24 = 24.dp
        val space32 = 32.dp
        val space48 = 48.dp
    }
    object Radius {
        val radiusFull = 999.dp
        val radiusMedia = 12.dp
        val radiusCard = 20.dp
        val radiusSheet = 28.dp
    }
    object Size {
        val sizeTarget = 48.dp
        val sizeAction = 56.dp
        val sizeBar = 48.dp
        val sizeDock = 64.dp
        val sizeTopBar = 56.dp
        val sizeNavBar = 64.dp
        val sizeIcon = 24.dp
        val sizeStateDisc = 72.dp
        val sizeRow = 116.dp
        val sizeContentMax = 480.dp
        val sizePageMax = 1280.dp
    }
    object Type {
        val display = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight(700), letterSpacing = -0.02.em)
        val title = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight(600), letterSpacing = -0.01.em)
        val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight(600))
        val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight(400))
        val label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(600), letterSpacing = 0.01.em)
        val caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(500))
        val micro = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(500))
        val figure = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(500))
    }
}
