package com.kipu.app.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DeliveryDining
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.feature.goals.presentation.goalIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconCatalogTest {

    @Test
    fun `every previous catalog icon key resolves to its exact previous vector`() {
        val previousCatalogIcons = mapOf(
            "tv" to Icons.Default.Tv,
            "movie" to Icons.Default.Movie,
            "theaters" to Icons.Default.Theaters,
            "videocam" to Icons.Default.Videocam,
            "confirmation_number" to Icons.Default.ConfirmationNumber,
            "headphones" to Icons.Default.Headphones,
            "music_note" to Icons.Default.MusicNote,
            "theater_comedy" to Icons.Default.TheaterComedy,
            "account_balance" to Icons.Default.AccountBalance,
            "account_balance_wallet" to Icons.Default.AccountBalanceWallet,
            "credit_card" to Icons.Default.CreditCard,
            "payments" to Icons.Default.Payments,
            "receipt" to Icons.Default.Receipt,
            "savings" to Icons.Default.Savings,
            "work" to Icons.Default.Work,
            "home" to Icons.Default.Home,
            "electric_bolt" to Icons.Default.ElectricBolt,
            "water_drop" to Icons.Default.WaterDrop,
            "wifi" to Icons.Default.Wifi,
            "build" to Icons.Default.Build,
            "cleaning_services" to Icons.Default.CleaningServices,
            "sports_esports" to Icons.Default.SportsEsports,
            "laptop" to Icons.Default.Laptop,
            "phone_android" to Icons.Default.PhoneAndroid,
            "cloud" to Icons.Default.Cloud,
            "devices" to Icons.Default.Devices,
            "restaurant" to Icons.Default.Restaurant,
            "shopping_cart" to Icons.Default.ShoppingCart,
            "local_cafe" to Icons.Default.LocalCafe,
            "storefront" to Icons.Default.Storefront,
            "fastfood" to Icons.Default.Fastfood,
            "local_bar" to Icons.Default.LocalBar,
            "directions_car" to Icons.Default.DirectionsCar,
            "directions_transit" to Icons.Default.DirectionsTransit,
            "local_gas_station" to Icons.Default.LocalGasStation,
            "flight" to Icons.Default.Flight,
            "pedal_bike" to Icons.Default.PedalBike,
            "medical_services" to Icons.Default.MedicalServices,
            "fitness_center" to Icons.Default.FitnessCenter,
            "spa" to Icons.Default.Spa,
            "pets" to Icons.Default.Pets,
            "school" to Icons.Default.School,
            "card_giftcard" to Icons.Default.CardGiftcard,
            "content_cut" to Icons.Default.ContentCut,
            "favorite" to Icons.Default.Favorite,
            "pie_chart" to Icons.Default.PieChart,
        )

        previousCatalogIcons.forEach { (key, expected) ->
            assertEquals("Key '$key' changed vector", expected, resolveKipuIcon(key))
        }
        assertEquals(Icons.Default.Label, resolveKipuIcon("non_existent_icon_key"))
        assertNull(findKipuIconItem("non_existent_icon_key"))
    }

    @Test
    fun `every previous category icon key and alias resolves to its exact previous vector`() {
        val previousCategoryIcons = mapOf(
            "delivery_dining" to Icons.Default.DeliveryDining,
            "toll" to Icons.Default.Toll,
            "local_fire_department" to Icons.Default.LocalFireDepartment,
            "cloud" to Icons.Default.Cloud,
            "smart_toy" to Icons.Default.SmartToy,
            "terminal" to Icons.Default.Terminal,
            "shopping_bag" to Icons.Default.ShoppingBag,
            "confirmation_number" to Icons.Default.ConfirmationNumber,
            "hotel" to Icons.Default.Hotel,
            "security" to Icons.Default.Security,
            "assignment" to Icons.Default.Assignment,
            "streaming" to Icons.Default.Tv,
            "video" to Icons.Default.Tv,
            "musica" to Icons.Default.MusicNote,
            "música" to Icons.Default.MusicNote,
            "audio" to Icons.Default.MusicNote,
            "car" to Icons.Default.DirectionsCar,
            "auto" to Icons.Default.DirectionsCar,
            "transporte" to Icons.Default.DirectionsCar,
            "transport" to Icons.Default.DirectionsCar,
            "barberia" to Icons.Default.ContentCut,
            "peluqueria" to Icons.Default.ContentCut,
            "corte" to Icons.Default.ContentCut,
            "recibo" to Icons.Default.Receipt,
            "factura" to Icons.Default.Receipt,
            "servicios" to Icons.Default.Receipt,
            "services" to Icons.Default.Receipt,
            "cart" to Icons.Default.ShoppingCart,
            "compras" to Icons.Default.ShoppingCart,
            "supermercado" to Icons.Default.ShoppingCart,
            "food" to Icons.Default.Restaurant,
            "comida" to Icons.Default.Restaurant,
            "alimentacion" to Icons.Default.Restaurant,
            "alimentación" to Icons.Default.Restaurant,
            "gym" to Icons.Default.FitnessCenter,
            "gimnasio" to Icons.Default.FitnessCenter,
            "deporte" to Icons.Default.FitnessCenter,
            "cafe" to Icons.Default.LocalCafe,
            "cafeteria" to Icons.Default.LocalCafe,
            "tienda" to Icons.Default.Storefront,
            "metro" to Icons.Default.DirectionsTransit,
            "bus" to Icons.Default.DirectionsTransit,
            "gasolina" to Icons.Default.LocalGasStation,
            "combustible" to Icons.Default.LocalGasStation,
            "vuelo" to Icons.Default.Flight,
            "viaje" to Icons.Default.Flight,
            "avion" to Icons.Default.Flight,
            "casa" to Icons.Default.Home,
            "hogar" to Icons.Default.Home,
            "luz" to Icons.Default.ElectricBolt,
            "electricidad" to Icons.Default.ElectricBolt,
            "agua" to Icons.Default.WaterDrop,
            "internet" to Icons.Default.Wifi,
            "cine" to Icons.Default.Movie,
            "pelicula" to Icons.Default.Movie,
            "salud" to Icons.Default.MedicalServices,
            "medico" to Icons.Default.MedicalServices,
            "farmacia" to Icons.Default.MedicalServices,
            "educacion" to Icons.Default.School,
            "colegio" to Icons.Default.School,
            "universidad" to Icons.Default.School,
            "masaje" to Icons.Default.Spa,
            "bienestar" to Icons.Default.Spa,
            "mascota" to Icons.Default.Pets,
            "veterinaria" to Icons.Default.Pets,
            "juegos" to Icons.Default.SportsEsports,
            "gamer" to Icons.Default.SportsEsports,
            "devices" to Icons.Default.Devices,
            "laptop" to Icons.Default.Devices,
            "tecnologia" to Icons.Default.Devices,
            "software" to Icons.Default.Devices,
            "limpieza" to Icons.Default.CleaningServices,
            "ahorro" to Icons.Default.Savings,
            "pago" to Icons.Default.Payments,
            "sueldo" to Icons.Default.Payments,
            "trabajo" to Icons.Default.Work,
            "folder" to Icons.Default.Folder,
            "regalo" to Icons.Default.CardGiftcard,
            "bici" to Icons.Default.PedalBike,
            "star" to Icons.Default.Star,
            "label" to Icons.Default.Label,
            "tag" to Icons.Default.Label,
            "etiqueta" to Icons.Default.Label,
            "category" to Icons.Default.Label,
            "categoria" to Icons.Default.Label,
            "categoría" to Icons.Default.Label,
        )

        previousCategoryIcons.forEach { (key, expected) ->
            assertEquals("Category key '$key' changed vector", expected, resolveCategoryIcon(key))
        }
        assertEquals(Icons.Default.Label, resolveCategoryIcon("unknown_category_icon"))
    }

    @Test
    fun `every previous goal icon key resolves to its exact previous vector and falls back to savings`() {
        val previousGoalIcons = mapOf(
            "savings" to Icons.Default.Savings,
            "laptop" to Icons.Default.LaptopMac,
            "shield" to Icons.Default.Shield,
            "flight" to Icons.Default.Flight,
            "home" to Icons.Default.Home,
            "car" to Icons.Default.DirectionsCar,
            "school" to Icons.Default.School,
            "smartphone" to Icons.Default.Smartphone,
        )

        previousGoalIcons.forEach { (key, expected) ->
            assertEquals("Goal key '$key' changed vector", expected, goalIcon(key).image)
        }
        assertEquals(Icons.Default.Savings, goalIcon(null).image)
        assertEquals(Icons.Default.Savings, goalIcon("unknown_goal_icon").image)
        // Extended catalog keys resolve cleanly for goals too.
        assertEquals(Icons.Default.Pets, goalIcon("pets").image)
    }

    @Test
    fun `search is accent insensitive and matches synonyms and categories`() {
        assertTrue(filterKipuIcons("educacion").any { it.key == "school" })
        assertTrue(filterKipuIcons("EDUCACIÓN").any { it.key == "school" })
        assertTrue(filterKipuIcons("musica").any { it.key == "music_note" })
        assertTrue(filterKipuIcons("pelicula").any { it.key == "movie" })
        assertTrue(filterKipuIcons("cafeteria").any { it.key == "local_cafe" })
        assertTrue(filterKipuIcons("cumpleanos").any { it.key == "cake" })
        assertTrue(filterKipuIcons("nino").any { it.key == "child_care" })
        assertTrue(filterKipuIcons("bano").any { it.key == "shower" })
        assertTrue(filterKipuIcons("vehiculo").any { it.key == "directions_car" })

        // Peru-specific synonyms
        assertTrue(filterKipuIcons("bcp").any { it.key == "account_balance" })
        assertTrue(filterKipuIcons("yape").any { it.key == "qr_code_2" })
        assertTrue(filterKipuIcons("sedapal").any { it.key == "water_drop" })
        assertTrue(filterKipuIcons("metropolitano").any { it.key == "directions_transit" })
        assertTrue(filterKipuIcons("polleria").any { it.key == "restaurant" })
        assertTrue(filterKipuIcons("chifa").any { it.key == "ramen_dining" })
        assertTrue(filterKipuIcons("inkafarma").any { it.key == "local_pharmacy" })
        assertTrue(filterKipuIcons("sunat").any { it.key == "balance" })
        assertTrue(filterKipuIcons("grifo").any { it.key == "local_gas_station" })

        // Multi-word query and category filter
        assertTrue(filterKipuIcons("comida rapida").any { it.key == "fastfood" })
        assertTrue(filterKipuIcons("bcp", category = "Finanzas y bancos").any { it.key == "account_balance" })
        assertFalse(filterKipuIcons("bcp", category = "Mascotas").any { it.key == "account_balance" })
    }

    @Test
    fun `catalog has no duplicate keys and covers every required category with valid keys`() {
        val seenKeys = mutableSetOf<String>()
        val keyRegex = Regex("^[a-z0-9_]+$")

        KipuIconCatalog.forEach { item ->
            val normalizedKey = item.key.lowercase()
            assertTrue("Duplicate icon key: ${item.key}", seenKeys.add(normalizedKey))
            assertTrue("Invalid icon key format: ${item.key}", keyRegex.matches(item.key))
            assertTrue("Icon key too long: ${item.key}", item.key.length <= 32)
            assertTrue("Blank label for ${item.key}", item.label.isNotBlank())
            assertTrue(
                "Category '${item.category}' for '${item.key}' not in KipuIconCategories",
                item.category != ICON_CATALOG_ALL_CATEGORY && item.category in KipuIconCategories,
            )
        }

        val requiredCategories = listOf(
            "Comida y bebida",
            "Transporte",
            "Hogar y servicios",
            "Salud",
            "Educación",
            "Compras",
            "Entretenimiento",
            "Viajes",
            "Finanzas y bancos",
            "Tecnología",
            "Mascotas",
            "Familia",
            "Trabajo",
            "Deportes",
            "Ahorro y metas",
            "Regalos",
        )
        requiredCategories.forEach { category ->
            assertTrue("Missing category tab: $category", category in KipuIconCategories)
            assertTrue(
                "Category '$category' has no icons",
                KipuIconCatalog.any { it.category == category },
            )
        }
    }
}
