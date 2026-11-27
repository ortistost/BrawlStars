package com.brawl.siralama

import java.text.Normalizer
import java.util.Locale

/** code: API'ye gönderilen kod. hasFlag false ise kendine ait bayrağı yoktur, ? gösterilir. */
data class Region(
    val en: String,
    val tr: String,
    val code: String,
    val hasFlag: Boolean,
    val isTerritory: Boolean,
)

val GLOBAL = Region("Global", "Dünya (Global)", "global", false, false)

fun flagEmoji(code: String): String =
    code.uppercase(Locale.ROOT).map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

/** Arama için: küçük harf (Türkçe kurallı), aksan ve Türkçe harfler sadeleştirilir. */
fun normalizeText(s: String): String =
    Normalizer.normalize(s.lowercase(Locale("tr")).replace('ı', 'i'), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

// İngilizce;Türkçe;Kod;İşaret  (R = bölge, N = kendi bayrağı yok)
private const val DATA = """
Afghanistan;Afganistan;AF
Åland Islands;Åland Adaları;AX;R
Albania;Arnavutluk;AL
Algeria;Cezayir;DZ
American Samoa;Amerikan Samoası;AS;R
Andorra;Andorra;AD
Angola;Angola;AO
Anguilla;Anguilla;AI;R
Antarctica;Antarktika;AQ;R
Antigua and Barbuda;Antigua ve Barbuda;AG
Argentina;Arjantin;AR
Armenia;Ermenistan;AM
Aruba;Aruba;AW;R
Ascension Island;Ascension Adası;AC;R
Australia;Avustralya;AU
Austria;Avusturya;AT
Azerbaijan;Azerbaycan;AZ
Bahamas;Bahamalar;BS
Bahrain;Bahreyn;BH
Bangladesh;Bangladeş;BD
Barbados;Barbados;BB
Belarus;Belarus;BY
Belgium;Belçika;BE
Belize;Belize;BZ
Benin;Benin;BJ
Bermuda;Bermuda;BM;R
Bhutan;Butan;BT
Bolivia;Bolivya;BO
Bosnia and Herzegovina;Bosna-Hersek;BA
Botswana;Botsvana;BW
Bouvet Island;Bouvet Adası;BV;RN
Brazil;Brezilya;BR
British Indian Ocean Territory;Britanya Hint Okyanusu Toprakları;IO;R
British Virgin Islands;Britanya Virjin Adaları;VG;R
Brunei;Brunei;BN
Bulgaria;Bulgaristan;BG
Burkina Faso;Burkina Faso;BF
Burundi;Burundi;BI
Cambodia;Kamboçya;KH
Cameroon;Kamerun;CM
Canada;Kanada;CA
Canary Islands;Kanarya Adaları;IC;R
Cape Verde;Yeşil Burun;CV
Caribbean Netherlands;Karayip Hollandası;BQ;RN
Cayman Islands;Cayman Adaları;KY;R
Central African Republic;Orta Afrika Cumhuriyeti;CF
Ceuta and Melilla;Ceuta ve Melilla;EA;RN
Chad;Çad;TD
Chile;Şili;CL
China;Çin;CN
Christmas Island;Christmas Adası;CX;R
Cocos (Keeling) Islands;Cocos (Keeling) Adaları;CC;R
Colombia;Kolombiya;CO
Comoros;Komorlar;KM
Congo (DRC);Kongo (Demokratik Cumhuriyeti);CD
Congo (Republic);Kongo (Cumhuriyeti);CG
Cook Islands;Cook Adaları;CK;R
Costa Rica;Kosta Rika;CR
Côte d'Ivoire;Fildişi Sahili;CI
Croatia;Hırvatistan;HR
Cuba;Küba;CU
Curaçao;Curaçao;CW;R
Cyprus;Kıbrıs;CY
Czech Republic;Çekya;CZ
Denmark;Danimarka;DK
Diego Garcia;Diego Garcia;DG;RN
Djibouti;Cibuti;DJ
Dominica;Dominika;DM
Dominican Republic;Dominik Cumhuriyeti;DO
Ecuador;Ekvador;EC
Egypt;Mısır;EG
El Salvador;El Salvador;SV
Equatorial Guinea;Ekvator Ginesi;GQ
Eritrea;Eritre;ER
Estonia;Estonya;EE
Ethiopia;Etiyopya;ET
Falkland Islands;Falkland Adaları;FK;R
Faroe Islands;Faroe Adaları;FO;R
Fiji;Fiji;FJ
Finland;Finlandiya;FI
France;Fransa;FR
French Guiana;Fransız Guyanası;GF;RN
French Polynesia;Fransız Polinezyası;PF;R
French Southern Territories;Fransız Güney Toprakları;TF;R
Gabon;Gabon;GA
Gambia;Gambiya;GM
Georgia;Gürcistan;GE
Germany;Almanya;DE
Ghana;Gana;GH
Gibraltar;Cebelitarık;GI;R
Greece;Yunanistan;GR
Greenland;Grönland;GL;R
Grenada;Grenada;GD
Guadeloupe;Guadeloupe;GP;RN
Guam;Guam;GU;R
Guatemala;Guatemala;GT
Guernsey;Guernsey;GG;R
Guinea;Gine;GN
Guinea-Bissau;Gine-Bissau;GW
Guyana;Guyana;GY
Haiti;Haiti;HT
Heard & McDonald Islands;Heard ve McDonald Adaları;HM;RN
Honduras;Honduras;HN
Hong Kong;Hong Kong;HK;R
Hungary;Macaristan;HU
Iceland;İzlanda;IS
India;Hindistan;IN
Indonesia;Endonezya;ID
Iran;İran;IR
Iraq;Irak;IQ
Ireland;İrlanda;IE
Isle of Man;Man Adası;IM;R
Israel;İsrail;IL
Italy;İtalya;IT
Jamaica;Jamaika;JM
Japan;Japonya;JP
Jersey;Jersey;JE;R
Jordan;Ürdün;JO
Kazakhstan;Kazakistan;KZ
Kenya;Kenya;KE
Kiribati;Kiribati;KI
Kosovo;Kosova;XK;R
Kuwait;Kuveyt;KW
Kyrgyzstan;Kırgızistan;KG
Laos;Laos;LA
Latvia;Letonya;LV
Lebanon;Lübnan;LB
Lesotho;Lesotho;LS
Liberia;Liberya;LR
Libya;Libya;LY
Liechtenstein;Lihtenştayn;LI
Lithuania;Litvanya;LT
Luxembourg;Lüksemburg;LU
Macau;Makao;MO;R
Macedonia (FYROM);Kuzey Makedonya;MK
Madagascar;Madagaskar;MG
Malawi;Malavi;MW
Malaysia;Malezya;MY
Maldives;Maldivler;MV
Mali;Mali;ML
Malta;Malta;MT
Marshall Islands;Marshall Adaları;MH
Martinique;Martinik;MQ;RN
Mauritania;Moritanya;MR
Mauritius;Mauritius;MU
Mayotte;Mayotte;YT;RN
Mexico;Meksika;MX
Micronesia;Mikronezya;FM
Moldova;Moldova;MD
Monaco;Monako;MC
Mongolia;Moğolistan;MN
Montenegro;Karadağ;ME
Montserrat;Montserrat;MS;R
Morocco;Fas;MA
Mozambique;Mozambik;MZ
Myanmar (Burma);Myanmar (Burma);MM
Namibia;Namibya;NA
Nauru;Nauru;NR
Nepal;Nepal;NP
Netherlands;Hollanda;NL
New Caledonia;Yeni Kaledonya;NC;R
New Zealand;Yeni Zelanda;NZ
Nicaragua;Nikaragua;NI
Niger;Nijer;NE
Nigeria;Nijerya;NG
Niue;Niue;NU;R
Norfolk Island;Norfolk Adası;NF;R
North Korea;Kuzey Kore;KP
Northern Mariana Islands;Kuzey Mariana Adaları;MP;R
Norway;Norveç;NO
Oman;Umman;OM
Pakistan;Pakistan;PK
Palau;Palau;PW
Palestine;Filistin;PS
Panama;Panama;PA
Papua New Guinea;Papua Yeni Gine;PG
Paraguay;Paraguay;PY
Peru;Peru;PE
Philippines;Filipinler;PH
Pitcairn Islands;Pitcairn Adaları;PN;R
Poland;Polonya;PL
Portugal;Portekiz;PT
Puerto Rico;Porto Riko;PR;R
Qatar;Katar;QA
Réunion;Réunion;RE;RN
Romania;Romanya;RO
Russia;Rusya;RU
Rwanda;Ruanda;RW
Saint Barthélemy;Saint Barthélemy;BL;RN
Saint Helena;Saint Helena;SH;R
Saint Kitts and Nevis;Saint Kitts ve Nevis;KN
Saint Lucia;Saint Lucia;LC
Saint Martin;Saint Martin;MF;RN
Saint Pierre and Miquelon;Saint Pierre ve Miquelon;PM;RN
Samoa;Samoa;WS
San Marino;San Marino;SM
São Tomé and Príncipe;São Tomé ve Príncipe;ST
Saudi Arabia;Suudi Arabistan;SA
Senegal;Senegal;SN
Serbia;Sırbistan;RS
Seychelles;Seyşeller;SC
Sierra Leone;Sierra Leone;SL
Singapore;Singapur;SG
Sint Maarten;Sint Maarten;SX;R
Slovakia;Slovakya;SK
Slovenia;Slovenya;SI
Solomon Islands;Solomon Adaları;SB
Somalia;Somali;SO
South Africa;Güney Afrika;ZA
South Korea;Güney Kore;KR
South Sudan;Güney Sudan;SS
Spain;İspanya;ES
Sri Lanka;Sri Lanka;LK
St. Vincent & Grenadines;Saint Vincent ve Grenadinler;VC
Sudan;Sudan;SD
Suriname;Surinam;SR
Svalbard and Jan Mayen;Svalbard ve Jan Mayen;SJ;RN
Swaziland;Esvatini;SZ
Sweden;İsveç;SE
Switzerland;İsviçre;CH
Syria;Suriye;SY
Taiwan;Tayvan;TW;R
Tajikistan;Tacikistan;TJ
Tanzania;Tanzanya;TZ
Thailand;Tayland;TH
Timor-Leste;Doğu Timor;TL
Togo;Togo;TG
Tokelau;Tokelau;TK;R
Tonga;Tonga;TO
Trinidad and Tobago;Trinidad ve Tobago;TT
Tristan da Cunha;Tristan da Cunha;TA;R
Tunisia;Tunus;TN
Turkey;Türkiye;TR
Turkmenistan;Türkmenistan;TM
Turks and Caicos Islands;Turks ve Caicos Adaları;TC;R
Tuvalu;Tuvalu;TV
U.S. Outlying Islands;ABD Küçük Harici Adaları;UM;RN
U.S. Virgin Islands;ABD Virjin Adaları;VI;R
Uganda;Uganda;UG
Ukraine;Ukrayna;UA
United Arab Emirates;Birleşik Arap Emirlikleri;AE
United Kingdom;Birleşik Krallık;GB
United States;Amerika Birleşik Devletleri;US
Uruguay;Uruguay;UY
Uzbekistan;Özbekistan;UZ
Vanuatu;Vanuatu;VU
Vatican City;Vatikan;VA
Venezuela;Venezuela;VE
Vietnam;Vietnam;VN
Wallis and Futuna;Wallis ve Futuna;WF;RN
Western Sahara;Batı Sahra;EH;R
Yemen;Yemen;YE
Zambia;Zambiya;ZM
Zimbabwe;Zimbabve;ZW
"""

val REGIONS: List<Region> = DATA.trim().lines().map { line ->
    val p = line.split(";")
    val mark = p.getOrElse(3) { "" }
    Region(p[0], p[1], p[2], 'N' !in mark, 'R' in mark)
}
