package cl.automarca.buk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Formas. El diseño redondea todo de forma pareja y generosa: tarjetas y tiles de
 * categoría a ~12 dp, campos a ~12 dp, y el botón flotante completamente circular.
 *
 * Los radios se leyeron del export; medirlos por píxel no dio un número confiable
 * porque el PNG vino a 1x y el antialiasing se come la curva. Si más adelante hay un
 * export a 2x o 3x, vale la pena reemplazar estos valores por los medidos.
 */
val FormasBuk = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * Esquema claro: el del diseño.
 *
 * El mapeo de roles no es mecánico. El teal es la identidad, así que va en `primary`.
 * El naranjo del botón flotante es la acción que el diseño quiere que se vea, así que
 * va en `secondary` — es lo que debería pintar los botones de "Entrada ahora" y
 * "Salida ahora", que son la acción destacada de esta app.
 *
 * `error` toma el coral de la cinta de descuento: es el único rojo del diseño, y acá
 * tiene un trabajo serio que hacer — una marca que no se pudo registrar.
 */
private val EsquemaClaro = lightColorScheme(
    primary = TealPrimary,
    onPrimary = Blanco,
    primaryContainer = TealLight,
    onPrimaryContainer = TealDark,

    secondary = NaranjoAccent,
    onSecondary = Blanco,
    secondaryContainer = NaranjoLight,
    onSecondaryContainer = NaranjoDark,

    tertiary = AzulTertiary,
    onTertiary = Blanco,
    tertiaryContainer = AzulLight,
    onTertiaryContainer = TextoPrincipal,

    error = CoralError,
    onError = Blanco,
    errorContainer = CoralLight,
    onErrorContainer = Color(0xFF7A2A31),

    background = GrisFondo,
    onBackground = TextoPrincipal,
    surface = Blanco,
    onSurface = TextoPrincipal,
    surfaceVariant = GrisCampo,
    onSurfaceVariant = TextoSecundario,
    outline = GrisBorde,
    outlineVariant = GrisCampo,
)

/**
 * Esquema oscuro. El diseño no trae uno, así que esto no se puede presentar como "lo
 * que dice Figma": es un complemento construido sobre el mismo teal, con las
 * superficies oscuras de [Color.kt]. Existe porque el tema XML de la app es
 * `DayNight` y sin esto la pantalla quedaría blanca y encandilando de noche.
 *
 * Los acentos se aclaran respecto del esquema claro: el teal y el naranjo del diseño,
 * tal cual, no alcanzan el contraste mínimo sobre fondo oscuro.
 */
private val EsquemaOscuro = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF063432),
    primaryContainer = TealDark,
    onPrimaryContainer = TealLight,

    secondary = NaranjoLight,
    onSecondary = Color(0xFF4A2A08),
    secondaryContainer = NaranjoDark,
    onSecondaryContainer = NaranjoLight,

    tertiary = AzulLight,
    onTertiary = Color(0xFF0C2B42),
    tertiaryContainer = Color(0xFF2E5B80),
    onTertiaryContainer = AzulLight,

    error = CoralLight,
    onError = Color(0xFF5C1A20),
    errorContainer = Color(0xFF8C3A41),
    onErrorContainer = CoralLight,

    background = FondoOscuro,
    onBackground = TextoOscuroPrincipal,
    surface = SuperficieOscura,
    onSurface = TextoOscuroPrincipal,
    surfaceVariant = SuperficieOscuraAlta,
    onSurfaceVariant = TextoOscuroSecundario,
    outline = Color(0xFF3C4448),
    outlineVariant = SuperficieOscuraAlta,
)

/**
 * Tema de la app. Sin color dinámico (Material You) a propósito: el punto de este
 * cambio es que la app se vea como el diseño, y el color dinámico la repintaría con
 * el fondo de pantalla del usuario. Además el equipo de validación en Android 11 (un
 * POS Nexgo N96) ni siquiera lo soporta — se introdujo en API 31.
 */
@Composable
fun BukTheme(
    oscuro: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (oscuro) EsquemaOscuro else EsquemaClaro,
        typography = TipografiaBuk,
        shapes = FormasBuk,
        content = content,
    )
}
