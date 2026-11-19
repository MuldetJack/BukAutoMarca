package cl.automarca.buk.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Paleta tomada del diseño de Figma, muestreando los píxeles del export en vez de
 * estimar a ojo: cada valor de acá es el color dominante de la región que se nombra,
 * no una aproximación.
 *
 * El diseño es de una app de compras, así que trae cinco colores de categoría que
 * en esa pantalla distinguen rubros (Groceries / Appliances / Fashion / Furniture).
 * Acá no hay rubros: el teal es la identidad, el naranjo es la acción destacada, y
 * los demás se reservan para los estados que esta app sí tiene — una marca que falló,
 * una confirmada, una que quedó en duda.
 */

/** Teal de identidad: logo, pin de ubicación, ícono de búsqueda, tile "Groceries". */
val TealPrimary = Color(0xFF50B0AC)
val TealDark = Color(0xFF3B8A87)
val TealLight = Color(0xFFBFE3E1)

/** Naranjo de acción: el botón flotante del carrito y el ítem activo de la barra inferior. */
val NaranjoAccent = Color(0xFFF4A054)
val NaranjoDark = Color(0xFFC87F3C)
val NaranjoLight = Color(0xFFFCE4CC)

/** Azul del tile "Appliances". */
val AzulTertiary = Color(0xFF5191C4)
val AzulLight = Color(0xFFD5E5F2)

/** Coral de la cinta de descuento. Es el rojo del diseño, así que es el color de fallo. */
val CoralError = Color(0xFFDF606A)
val CoralLight = Color(0xFFFAD9DC)

/** Verde del texto "Delivered". El diseño lo usa para "esto salió bien". */
val VerdeExito = Color(0xFF52BC99)

/** Morado del tile "Furniture". Reservado para el estado indeterminado. */
val MoradoDuda = Color(0xFF9A73D5)

/** Magenta del tile "Fashion". Sin rol asignado hoy; queda disponible. */
val Magenta = Color(0xFFAF5C93)

/**
 * Azul de la marca Buk. No sale del diseño de Figma: es el color del propio logo,
 * muestreado de `ic_launcher-playstore.png`. El logo real es un degradado vertical
 * (#2B48A4 arriba, #233790 abajo); este es el valor medio, que es lo que corresponde
 * para pintar una superficie plana detrás de la marca.
 *
 * Vive fuera del ColorScheme a propósito: no es un rol de Material, es identidad de
 * marca. Usarlo como `primary` repintaría toda la app de azul y borraría el teal del
 * diseño.
 */
val AzulBuk = Color(0xFF27409C)

// Neutros. El diseño apila tarjetas blancas sobre un gris muy claro y usa un gris
// azulado apenas más oscuro para los campos (la barra de búsqueda).
val Blanco = Color(0xFFFFFFFF)
val GrisFondo = Color(0xFFF6F6F6)
val GrisCampo = Color(0xFFEDEFF1)
val GrisBorde = Color(0xFFDDE1E5)

/** Texto principal: el gris azulado oscuro de "Mart" y de los títulos de sección. */
val TextoPrincipal = Color(0xFF494C5A)
val TextoSecundario = Color(0xFF8A8F9C)

// Superficies oscuras. El diseño no trae modo oscuro, así que estos no salen de él:
// son un complemento construido alrededor del mismo teal para que la app siga siendo
// legible de noche. Se marcan como derivados, no como valores del diseño.
val FondoOscuro = Color(0xFF14181B)
val SuperficieOscura = Color(0xFF1E2428)
val SuperficieOscuraAlta = Color(0xFF2A3136)
val TextoOscuroPrincipal = Color(0xFFE4E7E9)
val TextoOscuroSecundario = Color(0xFF9EA6AB)
