package cl.automarca.buk.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cl.automarca.buk.R

/**
 * Poppins, la tipografía del diseño.
 *
 * Se empaqueta en el APK (`res/font/`) en vez de usar fuentes descargables de Google
 * Play Services: el equipo objetivo de la validación en Android 11 es un POS Nexgo N96
 * con GMS incompleto, y una fuente que no llega deja la app con el tipo por defecto sin
 * avisar. Cuatro pesos, ~630 KB en total; la licencia (OFL) está en
 * `docs/licenses/OFL-Poppins.txt`.
 */
val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

/**
 * Escala tipográfica. El diseño usa pocos tamaños y se apoya en el peso para la
 * jerarquía: títulos de sección en SemiBold, cuerpo en Regular, etiquetas pequeñas en
 * Medium. Poppins es geométrica y de altura-x generosa, así que respira mejor con algo
 * más de interlineado que el valor por defecto de Material.
 *
 * Los tamaños son los de la escala de Material 3 ajustados a lo que se ve en el export;
 * el PNG vino a 1x (314 px de ancho), que no da para medir tamaños de fuente al punto,
 * así que esto es la escala estándar con la familia y los pesos del diseño, no una
 * transcripción exacta de cada valor.
 */
val TipografiaBuk = Typography(
    displaySmall = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
    ),
    // Títulos de tarjeta: "Categories", "Previous Order" en el diseño.
    titleLarge = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    // 15 sp por el mismo motivo que labelLarge: a 16 sp con Poppins, la etiqueta
    // "Modo ensayo (no marca de verdad)" empuja su Switch fuera del borde derecho.
    bodyLarge = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    // Texto dentro de botones y chips. Medium y no Bold: en el diseño las etiquetas
    // de los tiles se leen con peso medio, no pesado.
    // 14 sp y sin letter-spacing extra, igual que la escala de Material. Poppins es
    // notablemente mas ancha que la fuente por defecto del sistema: a 15 sp los
    // botones "Salida: 18:00" y "Pausar hasta..." partian el texto en dos lineas en
    // el equipo de prueba (720x1600, 360 dp de ancho). Verificado en el N96.
    labelLarge = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Poppins,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    ),
)
