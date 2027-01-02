package app.safety

import android.location.Location

// Station in-charge mobile numbers from official and directory listings; locations from Google Maps.
// Call each once before relying on it. A station without a location is skipped.
// post = police chowki: gets an SMS only, because it may not be staffed all day. The call goes to a thana.
class Station(val name: String, val phone: String, val lat: Double = 0.0, val lng: Double = 0.0, val post: Boolean = false)

val STATIONS = listOf(
    // Palwal, Hathin
    Station("City Palwal", "8930202027", 28.14047, 77.32780),
    Station("Camp Palwal", "8930202029", 28.13368, 77.32991),
    Station("Hathin", "8930202033", 28.04100, 77.23117),
    Station("Hathin Gate post", "8813999603", 28.14164, 77.31992, post = true),
    Station("Gadpuri", "8813999604", 28.25642, 77.28878),
    // Faridabad
    Station("Sadar Ballabgarh", "9582200133", 28.31880, 77.34753),
    Station("City Ballabgarh", "9582200132", 28.34010, 77.31985),
    Station("Mujesar", "9582200131", 28.36024, 77.30424),
    Station("Sector 31", "9582200122", 28.44754, 77.31627),
    Station("Central Faridabad", "9582200120", 28.38337, 77.32761),
    Station("Sector 7 Faridabad", "9582200134", 28.36916, 77.33529),
    Station("Sector 19 post", "9582200142", 28.42292, 77.31376, post = true),
    Station("Aggarsain Chowk post", "9582200170", 28.33950, 77.32710, post = true),
    Station("Sarai Khawaja", "9582200121", 28.48092, 77.31460),
    // Delhi
    Station("Sarita Vihar", "8750870921", 28.54020, 77.28150),
    Station("Badarpur", "1129894753", 28.49386, 77.30385),
    Station("Pandav Nagar", "8750870629", 28.62020, 77.30281),
    Station("New Friends Colony", "8750870924", 28.56233, 77.26738),
    Station("Hazrat Nizamuddin", "8750870926", 28.59220, 77.24383),
    Station("Civil Lines", "8750870127", 28.68864, 77.22162),
    Station("Timarpur (Gandhi Vihar)", "8750870130", 28.70664, 77.22417),
    Station("Mukherjee Nagar", "8750870231", 28.70005, 77.20883),
    // Ghaziabad
    Station("Indirapuram", "9643322921", 28.64382, 77.37183),
    Station("Vijay Nagar", "9643322918", 28.64624, 77.42212),
    Station("Crossings Republik", "9643327934", 28.63022, 77.43389),
    Station("Masuri", "9643322928", 28.68980, 77.55470),
    // Hapur
    Station("Pilkhuwa", "9454403424", 28.71072, 77.66644),
    Station("Hapur Nagar", "9454403413", 28.72967, 77.77507),
    Station("Hapur Dehat", "9454403414", 28.71827, 77.81241),
    Station("Hafizpur", "9454403412", 28.66689, 77.78470),
    // Within about 25 km of central Delhi (numbers as listed on Google Maps or police directories)
    Station("Connaught Place", "1123747100", 28.63003, 77.21420),
    Station("Sansad Marg", "1123361100", 28.62554, 77.21428),
    Station("Mandir Marg", "1123364100", 28.63823, 77.20278),
    Station("Karol Bagh", "8750870430", 28.65236, 77.19293),
    Station("Darya Ganj", "1123263240", 28.64203, 77.24081),
    Station("Chandni Chowk", "1123469507", 28.64893, 77.22204),
    Station("Chandni Mahal", "1123271751", 28.64238, 77.23294),
    Station("Kotwali", "1123953442", 28.65865, 77.23116),
    Station("Lajpat Nagar", "8750870927", 28.56842, 77.24048),
    Station("Amar Colony", "8750870931", 28.55935, 77.24064),
    Station("Kalkaji", "8750870930", 28.54734, 77.25622),
    Station("Hauz Khas", "1126867878", 28.54905, 77.20901),
    Station("Saket", "1129561300", 28.52622, 77.21725),
    Station("Vasant Vihar", "1126152577", 28.55771, 77.16872),
    Station("Delhi Cantt", "1125694444", 28.59900, 77.12409),
    Station("Patel Nagar", "1125874034", 28.65237, 77.15808),
    Station("Rajouri Garden", "1125453990", 28.65150, 77.12004),
    Station("Punjabi Bagh", "1125224162", 28.67448, 77.13175),
    Station("Uttam Nagar", "1125377425", 28.62529, 77.06480),
    Station("Dwarka North", "8750871022", 28.59092, 77.02836),
    Station("Dwarka South", "1125089326", 28.57811, 77.06678),
    Station("Dwarka Sector 23", "1128051585", 28.56451, 77.05894),
    Station("Model Town", "1127456072", 28.70242, 77.19374),
    Station("Adarsh Nagar", "1127674452", 28.70996, 77.17522),
    Station("Ashok Vihar", "1127243066", 28.69266, 77.17372),
    Station("Keshav Puram", "1127181325", 28.68395, 77.15964),
    Station("Prashant Vihar", "1127557184", 28.71799, 77.12725),
    Station("Seelampur", "1122562989", 28.67442, 77.26758),
    Station("Bhajanpura", "1122560741", 28.70082, 77.26431),
    Station("Preet Vihar", "8750870621", 28.63929, 77.29539),
    Station("Mayur Vihar", "8750870627", 28.60714, 77.30406),
    Station("Kalyan Puri", "1122772287", 28.61333, 77.31726),
    Station("Madhu Vihar", "8750870624", 28.62483, 77.30639),
    Station("Udyog Vihar Gurugram", "1242340200", 28.51265, 77.08027),
    Station("City Gurugram", "9999981833", 28.46355, 77.03414),
    Station("DLF Phase 1", "1242567223", 28.47568, 77.10558),
    Station("DLF Phase 2", "1242566387", 28.48739, 77.09121),
    // 25 to 50 km ring: Noida numbers from gbnagar.nic.in/police
    Station("Noida Sector 20", "8595902530", 28.58464, 77.32898),
    Station("Noida Sector 24", "8595902534", 28.58898, 77.35155),
    Station("Noida Sector 39", "8595902532", 28.56964, 77.35669),
    Station("Noida Sector 49", "8595902537", 28.56019, 77.36605),
    Station("Noida Sector 58", "8595902535", 28.60335, 77.36169),
    Station("Noida Sector 63", "8851066514", 28.62723, 77.39295),
    Station("Noida Sector 126", "8851066413", 28.54878, 77.31603),
    Station("Noida Phase 2", "8595902538", 28.53500, 77.41380),
    Station("Surajpur", "8595902540", 28.51807, 77.46679),
    Station("Bisrakh", "8595902546", 28.57079, 77.43781),
    Station("Knowledge Park", "8595902542", 28.47060, 77.50236),
    Station("Beta 2", "8595902541", 28.48383, 77.51200),
    Station("Kasna", "8595902543", 28.44823, 77.53110),
    Station("Dadri", "8595902549", 28.55212, 77.55487),
    // numbers as listed on Google Maps
    Station("Gurugram Sadar", "1242201476", 28.42948, 77.03796),
    Station("Gurugram Sector 29", "1242396700", 28.46283, 77.07300),
    Station("Gurugram Sector 56", "9999981823", 28.42496, 77.10331),
    Station("Badshahpur", "1242394062", 28.39039, 77.04876),
    Station("Sohna", "1242362225", 28.24580, 77.07192),
    Station("Dhauj", "1292981145", 28.35053, 77.20681),
    Station("Murthal", "1302482562", 29.02049, 77.06520),
    Station("Alipur", "1127708515", 28.79893, 77.13859),
    Station("Najafgarh", "1125016500", 28.60998, 76.98286),
    Station("Chhawla", "1125316300", 28.58689, 76.99496),
    Station("Loni Border", "9454404554", 28.71027, 77.29106),
    Station("Khekra", "1212233041", 28.86701, 77.28721),
    // East Delhi and Gautam Budh Nagar: numbers from official police lists
    Station("Laxmi Nagar", "8750870622", 28.63731, 77.27059),
    Station("Shakarpur", "8750870623", 28.63749, 77.27073),
    Station("Ghazipur", "8750870625", 28.62450, 77.33247),
    Station("Patparganj Industrial Area", "8750870626", 28.64508, 77.31582),
    Station("Mandawali", "8750870628", 28.62483, 77.30639),
    Station("New Ashok Nagar", "8750870631", 28.60377, 77.32352),
    Station("Noida Expressway", "8595902533", 28.49985, 77.40169),
    Station("Noida Phase 1", "8851065367", 28.58714, 77.32334),
    Station("Noida Phase 3", "8595902536", 28.60062, 77.37375),
    Station("Noida Sector 113", "8851066516", 28.57031, 77.39408),
    Station("Noida Sector 142", "8851066735", 28.50039, 77.43328),
    Station("Ecotech 1", "8595902545", 28.39604, 77.52408),
    Station("Ecotech 3", "8595902548", 28.54592, 77.45770),
    Station("Badalpur", "8595902547", 28.59742, 77.50737),
    Station("Dankaur", "9870395072", 28.35177, 77.55513),
    Station("Jarcha", "8595902550", 28.56894, 77.65588),
)

private const val MAX_METRES = 15_000f // farther than this: do not contact a wrong district

fun nearest(l: Location, post: Boolean = false, max: Float = MAX_METRES, sms: Boolean = false): Station? = STATIONS
    .filter { it.post == post && it.lat != 0.0 && (!sms || it.phone[0] in '6'..'9') }
    .map { s -> s to FloatArray(1).also { Location.distanceBetween(l.latitude, l.longitude, s.lat, s.lng, it) }[0] }
    .filter { it.second <= max }.minByOrNull { it.second }?.first
