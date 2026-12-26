package com.avtojournal.data

/**
 * Марки и модели для выбора: марка → модель → год (решение владельца 26.12.2026). Свой список, работает без интернета.
 * Нужен, чтобы одна и та же машина у всех называлась одинаково («Octavia», а не «Актавия» и «Октавиа»).
 * Нет в списке — человек вписывает сам. Строка: Марка | как ещё пишут | модели через запятую.
 */
object CarModels {
    private const val DATA = """
Acura|акура|ILX,Integra,MDX,RDX,RLX,TL,TLX,TSX,ZDX
Alfa Romeo|альфа ромео|147,156,159,166,Brera,Giulia,Giulietta,GT,MiTo,Stelvio,Tonale
Audi|ауди|80,100,A1,A2,A3,A4,A4 allroad,A5,A6,A6 allroad,A7,A8,e-tron,Q2,Q3,Q4 e-tron,Q5,Q7,Q8,Q8 e-tron,R8,S3,S4,S5,S6,RS3,RS4,RS6,TT
BMW|бмв|1 серии,2 серии,3 серии,4 серии,5 серии,6 серии,7 серии,8 серии,i3,i4,i5,i7,iX,iX1,iX3,M2,M3,M4,M5,X1,X2,X3,X4,X5,X6,X7,XM,Z3,Z4
BYD|бид|Atto 3,Dolphin,Han,Qin,Seagull,Seal,Seal U,Song Plus,Tang,Yuan Plus
Cadillac|кадиллак|ATS,BLS,CTS,CT4,CT5,CT6,Escalade,SRX,STS,XT4,XT5,XT6
Chery|чери|Amulet,Arrizo 7,Beat,Eastar,Elara,Jaggi,Kimo,QQ,Tiggo,Tiggo 2,Tiggo 4,Tiggo 5,Tiggo 7,Tiggo 8
Chevrolet|шевроле|Aveo,Blazer,Bolt,Camaro,Captiva,Cobalt,Corvette,Cruze,Epica,Equinox,Evanda,Express,Lacetti,Malibu,Niva,Orlando,Rezzo,Silverado,Spark,Suburban,Tacuma,Tahoe,Tracker,Trailblazer,Trax,Volt
Chrysler|крайслер|200,300C,300M,Grand Voyager,Pacifica,PT Cruiser,Sebring,Town & Country,Voyager
Citroen|ситроен|Berlingo,C1,C2,C3,C3 Aircross,C3 Picasso,C4,C4 Aircross,C4 Cactus,C4 Picasso,C5,C5 Aircross,C5 X,C6,C8,C-Crosser,C-Elysee,DS3,DS4,DS5,Jumper,Jumpy,Nemo,Saxo,SpaceTourer,Xantia,Xsara,Xsara Picasso
Cupra|купра|Ateca,Born,Formentor,Leon,Tavascan,Terramar
Dacia|дачия|Bigster,Dokker,Duster,Jogger,Lodgy,Logan,Logan MCV,Logan Stepway,Sandero,Sandero Stepway,Solenza,Spring
Daewoo|дэу,деу|Espero,Gentra,Lanos,Leganza,Matiz,Nexia,Nubira,Sens,Tacuma
Daihatsu|дайхатсу|Charade,Cuore,Materia,Sirion,Terios
Dodge|додж|Avenger,Caliber,Caravan,Challenger,Charger,Dart,Durango,Grand Caravan,Journey,Nitro,Ram
DS|дс|3,3 Crossback,4,5,7,7 Crossback,9
Fiat|фиат|500,500L,500X,Albea,Brava,Bravo,Croma,Doblo,Ducato,Fiorino,Freemont,Grande Punto,Idea,Linea,Marea,Multipla,Panda,Punto,Qubo,Scudo,Sedici,Stilo,Talento,Tipo,Ulysse
Ford|форд|B-Max,Bronco,C-Max,Connect,Courier,Custom,EcoSport,Edge,Escape,Escort,Explorer,F-150,Fiesta,Focus,Fusion,Galaxy,Grand C-Max,Ka,Kuga,Maverick,Mondeo,Mustang,Mustang Mach-E,Puma,Ranger,S-Max,Scorpio,Sierra,Taurus,Transit
Geely|джили|CK,Coolray,Emgrand,Emgrand EC7,Emgrand X7,FC,GC6,Geometry C,LC,Monjaro,MK,Tugella
GMC|гмс,джиэмси|Acadia,Savana,Sierra,Terrain,Yukon
Great Wall|грейт вол|Haval H3,Haval H5,Hover,Poer,Safe,Voleex C30,Wingle
Haval|хавал,хавейл|Dargo,F7,F7x,H2,H6,H9,Jolion,M6
Honda|хонда|Accord,Civic,Clarity,CR-V,CR-Z,Crosstour,e:NP1,e:NS1,Element,FR-V,HR-V,Insight,Jazz,Legend,M-NV,Odyssey,Pilot,Prelude,Shuttle,Stream,ZR-V
Hummer|хаммер|H1,H2,H3
Hyundai|хендай,хюндай,хундай,хёндэ|Accent,Atos,Bayon,Coupe,Creta,Elantra,Galloper,Genesis,Getz,Grandeur,H-1,H100,i10,i20,i30,i40,Ioniq,Ioniq 5,Ioniq 6,ix20,ix35,ix55,Kona,Lantra,Matrix,Palisade,Santa Fe,Solaris,Sonata,Staria,Terracan,Trajet,Tucson,Veloster,Venue,Veracruz
Infiniti|инфинити|EX,FX35,G25,G35,G37,JX,M35,M37,Q30,Q50,Q60,Q70,QX30,QX50,QX55,QX56,QX60,QX70,QX80
Isuzu|исузу|D-Max,MU-X,Rodeo,Trooper
Iveco|ивеко|Daily,Massif
JAC|джак|J2,J5,J6,JS4,S2,S3,S4,S5,T6,iEV7S
Jaguar|ягуар|E-Pace,F-Pace,F-Type,I-Pace,S-Type,X-Type,XE,XF,XJ,XK
Jeep|джип|Avenger,Cherokee,Commander,Compass,Gladiator,Grand Cherokee,Liberty,Patriot,Renegade,Wrangler
Kia|киа|Carens,Carnival,Ceed,Cerato,Clarus,EV3,EV5,EV6,EV9,Forte,K5,Magentis,Mohave,Niro,Opirus,Optima,Picanto,ProCeed,Rio,Seltos,Sephia,Shuma,Sorento,Soul,Spectra,Sportage,Stinger,Stonic,Telluride,Venga,XCeed
Lada|ваз,жигули,лада|2101,2102,2103,2104,2105,2106,2107,2108,2109,21099,2110,2111,2112,2113,2114,2115,2121,Granta,Kalina,Largus,Niva,Niva Legend,Niva Travel,Priora,Vesta,XRay
Lancia|лянча|Delta,Kappa,Lybra,Musa,Phedra,Thema,Thesis,Voyager,Ypsilon
Land Rover|ленд ровер,лэнд ровер|Defender,Discovery,Discovery Sport,Freelander,Range Rover,Range Rover Evoque,Range Rover Sport,Range Rover Velar
Leapmotor|липмотор|C10,C11,T03
Lexus|лексус|CT,ES,GS,GX,HS,IS,LBX,LC,LS,LX,NX,RC,RX,RZ,UX
Li Auto|ли авто,лисян|L6,L7,L8,L9,Mega
Lincoln|линкольн|Aviator,Continental,Corsair,MKC,MKX,MKZ,Nautilus,Navigator,Town Car
Mazda|мазда|2,3,5,6,121,323,626,BT-50,CX-3,CX-30,CX-5,CX-60,CX-7,CX-80,CX-9,MPV,MX-30,MX-5,Premacy,Tribute,Xedos 6,Xedos 9
Mercedes-Benz|мерседес,мерс|190,A-класс,B-класс,C-класс,CLA,CLK,CLS,Citan,E-класс,EQA,EQB,EQC,EQE,EQS,EQV,G-класс,GL,GLA,GLB,GLC,GLE,GLK,GLS,ML,R-класс,S-класс,SL,SLK,Sprinter,V-класс,Vaneo,Viano,Vito,W123,W124,X-класс
MG|эмджи|3,4,5,6,350,550,HS,Marvel R,ZS
Mini|мини|Clubman,Cooper,Countryman,Coupe,One,Paceman
Mitsubishi|митсубиси,мицубиси|ASX,Carisma,Colt,Eclipse,Eclipse Cross,Galant,Grandis,i-MiEV,L200,L300,L400,Lancer,Lancer Evolution,Mirage,Outlander,Outlander PHEV,Outlander Sport,Outlander XL,Pajero,Pajero Pinin,Pajero Sport,Space Runner,Space Star,Space Wagon
Nissan|ниссан|350Z,370Z,Almera,Almera Classic,Almera Tino,Altima,Ariya,Armada,GT-R,Interstar,Juke,Kubistar,Leaf,Maxima,Micra,Murano,Navara,Note,NV200,NV300,NV400,Pathfinder,Patrol,Primastar,Primera,Pulsar,Qashqai,Qashqai+2,Rogue,Sentra,Sunny,Teana,Terrano,Tiida,Townstar,Versa,X-Trail
Opel|опель|Adam,Agila,Ampera,Ampera-e,Antara,Astra,Calibra,Cascada,Combo,Corsa,Crossland,Frontera,Grandland,Insignia,Kadett,Karl,Meriva,Mokka,Monterey,Movano,Omega,Signum,Sintra,Tigra,Vectra,Vivaro,Zafira
Peugeot|пежо|106,107,108,205,206,207,208,301,306,307,308,309,405,406,407,408,508,605,607,806,807,1007,2008,3008,4007,4008,5008,Bipper,Boxer,Expert,Partner,RCZ,Rifter,Traveller
Porsche|порше|718,911,924,944,Boxster,Cayenne,Cayman,Macan,Panamera,Taycan
Ravon|равон|Gentra,Matiz,Nexia R3,R2,R4
Renault|рено|Arkana,Austral,Avantime,Captur,Clio,Dokker,Duster,Espace,Express,Fluence,Grand Scenic,Kadjar,Kangoo,Kaptur,Koleos,Laguna,Latitude,Lodgy,Logan,Master,Megane,Megane E-Tech,Modus,Rafale,Safrane,Sandero,Scenic,Symbol,Talisman,Trafic,Twingo,Vel Satis,Zoe
Rover|ровер|25,45,75,200,400,600,820
Saab|сааб|9-3,9-5,900,9000
Seat|сеат|Alhambra,Altea,Altea XL,Arona,Arosa,Ateca,Cordoba,Exeo,Ibiza,Inca,Leon,Mii,Tarraco,Toledo
Skoda|шкода|105,120,Citigo,Elroq,Enyaq,Fabia,Favorit,Felicia,Forman,Kamiq,Karoq,Kodiaq,Octavia,Octavia Scout,Octavia Tour,Rapid,Roomster,Scala,Superb,Yeti
Smart|смарт|#1,#3,Forfour,Fortwo,Roadster
SsangYong|ссангйонг,санг йонг,ссанг йонг|Actyon,Actyon Sports,Korando,Kyron,Musso,Rexton,Rodius,Stavic,Tivoli,Torres,XLV
Subaru|субару|Ascent,B9 Tribeca,BRZ,Crosstrek,Forester,Impreza,Justy,Legacy,Levorg,Outback,Solterra,Tribeca,WRX,XV
Suzuki|сузуки|Across,Alto,Baleno,Celerio,Grand Vitara,Ignis,Jimny,Kizashi,Liana,S-Cross,Samurai,Splash,Swace,Swift,SX4,Vitara,Wagon R+
Tesla|тесла|Cybertruck,Model 3,Model S,Model X,Model Y,Roadster
Toyota|тойота|4Runner,Auris,Avalon,Avensis,Avensis Verso,Aygo,bZ4X,C-HR,Camry,Carina,Celica,Corolla,Corolla Cross,Corolla Verso,FJ Cruiser,Fortuner,GR86,GT86,Hiace,Highlander,Hilux,iQ,Land Cruiser,Land Cruiser Prado,Matrix,Mirai,Picnic,Previa,Prius,ProAce,RAV4,Sequoia,Sienna,Starlet,Supra,Tacoma,Tundra,Urban Cruiser,Venza,Verso,Yaris,Yaris Cross,Yaris Verso
Volkswagen|фольксваген,фольцваген,vw|Amarok,Arteon,Atlas,Beetle,Bora,Caddy,California,Caravelle,Corrado,Crafter,Eos,Fox,Golf,Golf Plus,Golf Sportsvan,ID. Buzz,ID.3,ID.4,ID.5,ID.6,ID.7,Jetta,LT,Lupo,Multivan,New Beetle,Passat,Passat Alltrack,Passat CC,Phaeton,Pointer,Polo,Scirocco,Sharan,T-Cross,T-Roc,Taigo,Tiguan,Tiguan Allspace,Touareg,Touran,Transporter,up!,Vento
Volvo|вольво|240,340,440,460,740,850,940,960,C30,C40,C70,EX30,EX90,S40,S60,S70,S80,S90,V40,V50,V60,V70,V90,XC40,XC60,XC70,XC90
Zeekr|зикр|001,007,009,X,7X
Богдан||2110,2111,2310
ГАЗ|волга,газель,gaz|21 Волга,24 Волга,2410 Волга,3102 Волга,3110 Волга,31105 Волга,53,66,Газель,Газель Next,Соболь
ЗАЗ|zaz,запорожец|965,966,968,Forza,Lanos,Sens,Vida,Славута,Таврия
ИЖ|izh|2125 Комби,2126 Ода,2715,412
Москвич|moskvich|2140,2141,403,407,408,412
УАЗ|uaz|3151,3303,3741 Буханка,452 Буханка,469,Hunter,Patriot,Pickup
"""

    private data class Brand(val name: String, val aliases: List<String>, val models: List<String>)

    private val all: List<Brand> by lazy {
        DATA.trim().lines().map { line ->
            val (n, a, m) = line.split('|')
            Brand(n, a.split(',').filter { it.isNotBlank() }, m.split(','))
        }
    }

    val brands: List<String> get() = all.map { it.name }

    /** Частые в Украине, Молдове и Румынии — сверху списка. */
    val popular = listOf("Volkswagen", "Skoda", "Renault", "Opel", "Ford", "Toyota", "BMW", "Mercedes-Benz", "Audi", "Hyundai", "Kia", "Daewoo", "Dacia", "Lada")

    private fun find(brand: String): Brand? {
        val b = brand.trim().substringBefore(" (")
        return all.firstOrNull { it.name.equals(b, true) } ?: all.firstOrNull { x -> x.aliases.any { it.equals(b, true) } }
    }

    fun models(brand: String): List<String> = if (brand.isBlank()) emptyList() else find(brand)?.models.orEmpty()

    /** Поиск марки: латиницей, кириллицей, с опечаткой. */
    fun searchBrands(query: String): List<String> = rank(query, all, { it.name }, { listOf(it.name) + it.aliases }).map { it.name }

    /** Поиск модели внутри марки: «октавия», «актав», «пасат». */
    fun searchModels(brand: String, query: String): List<String> = rank(query, models(brand), { it }, { listOf(it) })

    /** Точное начало → начало слова → внутри → похоже с опечаткой. */
    private fun <T> rank(query: String, items: List<T>, name: (T) -> String, keys: (T) -> List<String>): List<T> {
        val q = key(query)
        if (q.isEmpty()) return items
        val exact = query.trim().lowercase()
        fun score(k: String): Int {
            val low = k.lowercase()
            val s = key(k)
            return when {
                low == exact || s == q -> 0
                low.startsWith(exact) || s.startsWith(q) -> 1
                low.split(' ', '-').any { it.startsWith(exact) || key(it).startsWith(q) } -> 2
                q.length >= 2 && s.contains(q) -> 3
                // цифры не «опечатка»: 206 и 207 — разные машины
                q.length >= 4 && q.none { it.isDigit() } && typos(q, s) <= (if (q.length >= 7) 2 else 1) -> 4
                else -> 9
            }
        }
        return items.map { it to keys(it).minOf(::score) }.filter { it.second < 9 }
            .sortedWith(compareBy({ it.second }, { name(it.first).length })).map { it.first }
    }

    /** Сколько букв отличается начало слова от набранного (человек мог не дописать). */
    private fun typos(q: String, s: String): Int = (q.length - 1..q.length + 1).filter { it in 1..s.length }.minOfOrNull { distance(q, s.take(it)) } ?: 9

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    private val cyr = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i",
        'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f",
        'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sh", 'ъ' to "", 'ы' to "i", 'ь' to "", 'э' to "e", 'ю' to "u", 'я' to "ia",
        'і' to "i", 'ї' to "i", 'є' to "e", 'ґ' to "g",
    )

    /** Как слышится: «Октавия», «Octavia» и «Oktavia» дают одно и то же. */
    private fun key(s: String): String {
        val t = s.lowercase().replace("дж", "j").map { cyr[it] ?: it.toString() }.joinToString("").filter { it.isLetterOrDigit() }
            .replace("ck", "k").replace("ch", "\u0001").replace('c', 'k').replace('q', 'k').replace('w', 'v').replace('y', 'i').replace("ph", "f").replace("x", "ks")
        val out = StringBuilder()
        for (ch in t) if (out.isEmpty() || out.last() != ch || ch.isDigit()) out.append(ch)
        return out.toString()
    }

    /** Годы для выбора: от следующего до 1950-го. Старше — вписать. */
    fun years(nowYear: Int): List<String> = (nowYear + 1 downTo 1950).map { it.toString() }
}
