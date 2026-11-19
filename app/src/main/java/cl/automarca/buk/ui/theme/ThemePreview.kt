package cl.automarca.buk.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/**
 * Catálogo del sistema visual: paleta, escala tipográfica y botones, en un solo
 * panel y en los dos esquemas.
 *
 * Sirve para dos cosas concretas. Una, revisar el tema sin compilar e instalar en
 * un equipo. Dos, y más importante, hacer visible el esquema oscuro: no sale del
 * diseño de Figma —que no trae uno— sino que está construido a mano alrededor del
 * mismo teal, así que es la parte del tema con más probabilidad de quedar mal sin
 * que nadie se entere. Acá se ve al lado del claro.
 */
@Preview(name = "Sistema visual · claro", showBackground = true, heightDp = 900)
@Preview(
    name = "Sistema visual · oscuro",
    showBackground = true,
    heightDp = 900,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PreviewSistemaVisual() {
    BukTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Seccion("Paleta") {
                    val c = MaterialTheme.colorScheme
                    Muestra("primary", c.primary, c.onPrimary)
                    Muestra("secondary (acción)", c.secondary, c.onSecondary)
                    Muestra("tertiary", c.tertiary, c.onTertiary)
                    Muestra("error", c.error, c.onError)
                    Muestra("surface", c.surface, c.onSurface)
                    Muestra("background", c.background, c.onBackground)
                    Muestra("surfaceVariant", c.surfaceVariant, c.onSurfaceVariant)
                }

                Seccion("Tipografía · Poppins") {
                    val t = MaterialTheme.typography
                    Text("Display Small", style = t.displaySmall)
                    Text("Headline Small", style = t.headlineSmall)
                    Text("Title Large", style = t.titleLarge)
                    Text("Title Medium", style = t.titleMedium)
                    Text("Body Large · el texto de las filas", style = t.bodyLarge)
                    Text("Body Medium · el detalle del historial", style = t.bodyMedium)
                    Text("Label Large · el texto de los botones", style = t.labelLarge)
                    Text("Label Small", style = t.labelSmall)
                }

                Seccion("Botones") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {}) { Text("Primario") }
                        OutlinedButton(onClick = {}) { Text("Contorno") }
                        TextButton(onClick = {}) { Text("Texto") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {}, enabled = false) { Text("Deshabilitado") }
                    }
                }

                Seccion("Formas") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FormaDemo("small", MaterialTheme.shapes.small)
                        FormaDemo("medium", MaterialTheme.shapes.medium)
                        FormaDemo("large", MaterialTheme.shapes.large)
                    }
                }
            }
        }
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            contenido()
        }
    }
}

/** Una fila de paleta: el color pintado, su nombre de rol y su hex. */
@Composable
private fun Muestra(nombre: String, fondo: Color, contenido: Color) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(fondo, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center,
        ) {
            Text("Aa", color = contenido, style = MaterialTheme.typography.labelMedium)
        }
        Column {
            Text(nombre, style = MaterialTheme.typography.bodyMedium)
            Text(hex(fondo), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun FormaDemo(etiqueta: String, forma: androidx.compose.ui.graphics.Shape) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(56.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, forma),
        )
        Text(etiqueta, style = MaterialTheme.typography.labelSmall)
    }
}

/** `#RRGGBB` a partir del color compuesto, para leer el valor en el propio panel. */
private fun hex(c: Color): String {
    val r = (c.red * 255).toInt()
    val g = (c.green * 255).toInt()
    val b = (c.blue * 255).toInt()
    return "#%02X%02X%02X".format(r, g, b)
}
