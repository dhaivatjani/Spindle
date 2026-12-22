package com.localplayer

import java.text.Normalizer

/**
 * Urdu, and Punjabi in Urdu letters, in English letters. Common words come from a list, as Urdu does not write most
 * short vowels. The others are guesses, so a version someone wrote is always better.
 */
fun readUrdu(text: String) = WORD.replace(Normalizer.normalize(text, Normalizer.Form.NFKC)) { found ->
    val word = found.value.map { SAME_LETTER[it] ?: it }.joinToString("")
    COMMON[word.filterNot { it in MARKS }] ?: spell(word)
}.map { SIGNS[it] ?: it }.joinToString("")

private val WORD = Regex("[\u0620-\u0669\u0670-\u06D3\u06D5\u06F0-\u06F9]+")
private const val MARKS = "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652\u0654\u0670\u0640"
private val SAME_LETTER = mapOf('ي' to 'ی', 'ى' to 'ی', 'ك' to 'ک', 'ه' to 'ہ', 'ە' to 'ہ', 'ۀ' to 'ہ', 'ة' to 'ت', 'أ' to 'ا', 'إ' to 'ا')
private val SIGNS = mapOf('،' to ',', '؛' to ';', '؟' to '?', '۔' to '.')

private val LETTERS = mapOf(
    'ب' to "b", 'پ' to "p", 'ت' to "t", 'ٹ' to "t", 'ث' to "s", 'ج' to "j", 'چ' to "ch", 'ح' to "h", 'خ' to "kh", 'د' to "d",
    'ڈ' to "d", 'ذ' to "z", 'ر' to "r", 'ڑ' to "d", 'ز' to "z", 'ژ' to "zh", 'س' to "s", 'ش' to "sh", 'ص' to "s", 'ض' to "z",
    'ط' to "t", 'ظ' to "z", 'غ' to "gh", 'ف' to "f", 'ق' to "q", 'ک' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n",
    'ݨ' to "n", 'ہ' to "h"
)

private fun spell(word: String): String {
    val all = ArrayList<Syllable>()
    val rest = StringBuilder()
    /** Gives the vowel to the last consonant, or lets it stand alone if that has one already. */
    fun vowel(sound: String) {
        val last = all.lastOrNull()
        if (last != null && last.vowel == null) last.vowel = sound else all += Syllable("", sound, false)
    }
    for ((i, letter) in word.withIndex()) {
        val last = all.lastOrNull()
        val next = word.getOrNull(i + 1)
        when (letter) {
            'آ' -> vowel("aa")
            'ا' -> when {
                last != null -> vowel("aa")
                next == 'و' || next == 'ی' -> all += Syllable("", null, false)
                else -> vowel("a")
            }
            'و' -> when {
                last?.vowel == "u" -> last.vowel = "oo"
                last?.vowel == "a" && last.consonant != "" -> last.vowel = "au"
                last == null || last.vowel != null || next != null && next in "اآے" || next == 'ی' && word.getOrNull(i + 2) != 'ا' ->
                    if (next == 'ں') all += Syllable("", "o", false) else all += Syllable("w", null, false)
                else -> vowel("o")
            }
            'ی' -> when {
                last == null -> all += Syllable("y", null, false)
                last.vowel == "i" -> last.vowel = "ee"
                last.vowel == "a" && last.consonant != "" && word[i - 1] != 'ئ' -> last.vowel = "ai"
                next == 'ں' && i + 2 == word.length -> vowel("e")
                last.vowel != null && next != null && word[i - 1] != 'ئ' -> all += Syllable("y", null, false) // "aaya"
                else -> vowel("ee")
            }
            'ے' -> vowel("e")
            'ؤ' -> vowel("o")
            'ئ' -> if (last?.vowel == null) vowel("a")
            'ع' -> if (last == null) all += Syllable("", null, false) else if (last.vowel == null && next != 'ا') last.vowel = "aa"
            'ں' -> last?.nasal = true
            'ھ' -> if (last != null && last.vowel == null && !last.consonant.endsWith("h")) last.consonant += "h" else if (last?.vowel != null) all += Syllable("h", null, false)
            'ہ' -> if (next == null && last != null && last.vowel == null) last.vowel = "aa" else {
                if (last != null && last.vowel == null && next in LETTERS) last.vowel = "e" // As in "kehna".
                all += Syllable("h", null, false)
            }
            '\u064E' -> if (last?.vowel == null) last?.vowel = "a"
            '\u0650' -> if (last?.vowel == null) last?.vowel = "i"
            '\u064F' -> if (last?.vowel == null) last?.vowel = "u"
            '\u0651' -> last?.doubled = true
            in '۰'..'۹' -> rest.append('0' + (letter - '۰'))
            in '٠'..'٩' -> rest.append('0' + (letter - '٠'))
            else -> LETTERS[letter]?.let {
                // An "n" before these belongs to the syllable before it: "pasand", "sang".
                val closes = letter == 'ن' && all.isNotEmpty() && next != null && next in "بپتٹجچدڈزسقکگ"
                all += Syllable(it, if (closes) "" else null, false)
            }
        }
    }
    return readSyllables(all) + rest
}

private val COMMON: Map<String, String> by lazy {
    """
    میں main تو tu توں tu ہے hai ہیں hain نہ na نا na دل dil سے se ہو ho کے ke یہ ye کیا kya تیرے tere ہی hi جو jo اللہ allah بھی bhi
    نہیں nahi نئیں nai نئ nai یا ya میری meri دے de میرے mere تیری teri وے ve کی ki تم tum وہ wo اب ab نی ni تے te کو ko پیار pyaar
    بے be نے ne تیرا tera میرا mera کیوں kyun لے le پھر phir فیر fer تینوں tainu مینوں mainu ہم hum جا ja کوئی koi تھا tha دی di پر par
    اس us کا ka کبھی kabhi کدی kadi اور aur تجھے tujhe مجھے mujhe یاد yaad سی si دور door ہوں hoon جانے jaane کر kar اک ik ایک ek یار yaar
    آ aa گئی gayi کچھ kuch کجھ kujh گے ge گیا gaya وی vi کہ ke آج aaj اج ajj اے ae بس bas پار paar سانوں saanu ساہنوں saanu نوں nu گل gal
    گلاں gallan ہائے haaye پہ pe ہاں haan رہا raha آئی aayi رات raat بن bin زندگی zindagi ان in او o باتیں baatein گا ga بنا bina تھی thi
    کرو karo اپنی apni ساری saari گی gi ہر har جاں jaan بات baat ساتھ saath مجھ mujh آں aan پل pal رہ reh تجھ tujh مانے maane ایسے aise
    مل mil کروں karoon خود khud وچوں vichon وچ vich جان jaan جب jab جد jad نال naal کریں karein بہت bahut یوں yun آنکھوں aankhon آنکھیں aankhein
    سارے saare دنیا duniya ایہہ eh ایہ eh کیتا keeta کیتی keeti من man چھوڑ chhod یہاں yahan جیسے jaise جیسا jaisa جیسی jaisi لگا laga کہہ keh
    جائیں jaayein کہاں kahan کتھے kithe کتھاں kithan کہیں kahin سا sa کیسی kaisi کیسے kaise کیسا kaisa باقی baaqi مر mar مگر magar خواب khwab
    رہوں rahoon رے re لگے lage ہوئی hui ہوئے hue ہوا hua دوں doon چیز cheez جینا jeena امید umeed بہہ beh اپنے apne اپنا apna دا da ساڈے saade
    ساڈی saadi ساڈا saada جی ji نام naam رہے rahe رہی rahi لیے liye لئے liye لئی layi پے pe لگ lag ملے mile ہوو hovo آؤ aao سوال sawaal
    گئے gaye سن sun تھے the لا la آپ aap ایں ain توڑ tod کہوں kahoon سب sab چل chal دو do محبت mohabbat محبتاں mohabbatan و o دن din
    لوں loon حال haal خدا khuda ایسی aisi ایسا aisa ادھوری adhoori ادھورا adhoora اتے utte رکھ rakh نظر nazar وہی wahi آئے aaye آیا aaya
    اتنا itna اتنی itni چاہوں chaahun مٹی mitti فاصلہ faasla فاصلے faasle کراں karan دیاں diyan گھر ghar یہی yahi بھر bhar زمانہ zamana
    زمانے zamane صبح subah چاہ chaah جاندی jaandi جاندا jaanda جیئے jiye پتا pata پتہ pata بھلا bhula بدل badal کرے kare کل kal غم gham
    دیں dein پاس paas جانا jaana ہمیں humein کمال kamaal کتنی kitni کتنا kitna کتنے kitne نیں ne راہ raah ندی nadi چلو chalo چلے chale
    شاء shaa ضد zid تمہیں tumhein تمہارا tumhara تمہاری tumhari تمہارے tumhare ہمارا hamara ہماری hamari ہمارے hamare قسم qasam کہا kaha
    کہی kahi کہنا kehna سنے sune سنو suno چار chaar پہلاں pehlan پہلے pehle پہلا pehla پہلی pehli بعد baad اسے use انہیں unhein جنہیں jinhein
    کرنے karne کرنا karna کرتا karta کرتے karte کرتی karti کول kol بتا bata بتاؤ batao کج kujh آگے aage پیچھے peeche لیکن lekin جاؤں jaaun
    جاؤ jaao جائے jaaye وجہ wajah راضی raazi بھائی bhai کسی kisi کسے kise کس kis جس jis جسے jise عشق ishq خوش khush خوشی khushi ہاتھ haath
    ہتھ hath شہر sheher دریا dariya بھول bhool وقت waqt تھیں thi لو lo نگاہ nigaah نگاہیں nigaahein بنائی banayi اکھیاں akhiyan
    لڑ lad جدوں jadon جواب jawaab سزا saza بول bol والا wala والی wali والے wale جاواں jaavan خالی khaali طرح tarah شروع shuru
    ابھی abhi سمجھ samajh لکھ likh دیکھا dekha دیکھ dekh دیکھو dekho دیکھوں dekhoon دیکھے dekhe چہرہ chehra چہرے chehre بار baar ملا mila
    جہاں jahan لمبییاں lambiyan ربا rabba رب rab ویکھ vekh تاں taan ملتا milta ملتی milti ملتے milte خبر khabar کھو kho مجبوری majboori
    جدائی judaai جدائیاں judaaiyan تنہا tanha تنہائی tanhaai ذرا zara بھر bhar تک tak سو so ہونا hona ہوتا hota ہوتی hoti ہوتے hote ہوگا hoga
    ہوگی hogi جاتا jaata جاتی jaati جاتے jaate آتا aata آتی aati آتے aate دیا diya دیے diye لیا liya لی li لیں lein رہتا rehta رہتی rehti
    رہتے rehte رہنا rehna کہتے kehte کہتا kehta کہتی kehti جھوم jhoom سوہنا sohna سوہنی sohni سوہنیا sohniya چن chann وفا wafa شکر shukar
    شکرا shukran لگدا lagda لگدی lagdi ہندا hunda ہندی hundi دس dass سج saj سجن sajan ماہی maahi ماہیا maahiya کلی kalli حسن husn صنم sanam
    دعا dua دوا dawa روح rooh موت maut درد dard فکر fikar ذکر zikar قدر qadar صبر sabar عمر umar اثر asar سفر safar ہوش hosh عاشق aashiq
    معلوم maloom شاعر shaayar شام shaam بھروسہ bharosa مشکل mushkil منزل manzil محفل mehfil دشمن dushman بچپن bachpan اکیلا akela اکیلے akele
    کون kaun اوہ oh مینڈا menda میڈا meda سنگ sang رنگ rang بارش baarish آسمان aasmaan زمین zameen سمندر samandar چاند chaand سورج sooraj
    الف alif قلم qalam ضروری zaroori نکل nikal نکلی nikli نکلا nikla لکھا likha لکھتا likhta پوچھ pooch پوچھا poocha سکون sukoon جنون junoon
    کھڑا khada پڑا pada پڑے pade پڑی padi بڑا bada بڑی badi بڑے bade تھوڑا thoda تھوڑی thodi گزاری guzaari گزر guzar دوست dost شوق shauq قصے qisse
    حصے hisse اگر agar ورنہ warna شاید shaayad ہمیشہ hamesha کیونکہ kyunki مجھکو mujhko تجھکو tujhko مجھسے mujhse تجھسے tujhse کیہ ki اپ aap
    ماریا maariya ٹھگیاں thaggiyan لگایا lagaya دیواراں deewaran اچیاں uchiyan اچا ucha تیریاں teriyan تیریا teriya میریاں meriyan واری vaari
    دیوانی deewani دیوانہ deewana دیوانا deewana انسان insaan دکھاوے dikhaave لگاوے lagaave ترسنا tarasna کوٹھے kothe کوٹھڑا kothda لگائی lagayi ایس es
    سمجھاں samjhan لمی lammi قسمت qismat رہو raho آزاد azaad دھوپ dhoop ہنسا hansa سچ sach کھود khod مجبور majboor دھڑکتا dhadakta دھڑکن dhadkan نئی nayi
    قبول qubool پرایا paraya بھلایا bhulaya بھلانا bhulana برا bura سمجھاواں samjhavan خوبی khoobi باری baari دینا dena لینا lena الوداع alvida پہلو pehlu
    بیٹھے baithe بیٹھا baitha بیٹھی baithi اٹھ uth چند chand گھڑیاں ghadiyan گھڑیا ghadeya گھڑی ghadi خوبصورت khoobsurat دوسرے doosre دوسرا doosra
    کاغذ kaagaz گمان gumaan شاعری shaayri رسمیں rasmein روایتی rivaayati روایت rivaayat جھوٹ jhooth جھوٹا jhootha جھوٹھا jhootha جھوٹے jhoothe نور noor
    چاہیے chaahiye ویسا waisa ویسے waise تحفے tohfe اپنوں apnon غیروں ghairon گلہ gila رویا roya بچھڑنے bichhadne بچھڑنا bichhadna دوری doori دوریاں dooriyan
    سکھ sukh دکھ dukh تکیا takkeya ہویا hoya چاہندا chaahunda رہواں rahvan لگیاں laggiyan ایہناں ehna نیناں naina نین nain دیندے dende دیندی dendi لیندی laindi
    خیال khayaal اداواں adaavan ادا ada آؤندا aaunda پاؤندا paaunda آؤندیاں aaundiyan ول wal لوکاں lokan لوکی loki خبراں khabran پکیاں pakkiyan
    جھوٹھیاں jhoothiyan سچیاں sachiyan سچا sacha سچے sache سچی sachi سینے seene سینہ seena لاواں laavan کرکے karke چین chain خوشیاں khushiyan خوشیوں khushiyon
    پچھے piche ذات zaat کولوں kolon مستانی mastani بھل bhul نالے naale ٹٹیا tuteya بھاویں bhaavein کنارا kinara کنارے kinare کینارا kinara سہارا sahara
    ترانا tarana فسانا fasana فسانہ fasana آپنا aapna منظور manzoor رہیں rahein دستور dastoor روکیں rokein مری meri مرے mere قید qaid ترستے taraste راتاں raatan
    اساں assan معافی maafi کافی kaafi لیتی leti لیتا leta لیتے lete دیتی deti دیتا deta دیتے dete حویلی haveli اکیلی akeli وارث waaris چھاؤں chaaon روپ roop
    جتنی jitni جتنا jitna لکھنا likhna لکھنے likhne لکھوں likhoon سیاہی siyaahi پریشان pareshan کتاب kitaab کتابیں kitaabein گزرا guzra گزرے guzre ادھر idhar
    نرم narm سخت sakht بدبخت badbakht اداسی udaasi اداس udaas طرف taraf ترف taraf بھرم bharam محلے mohalle گانے gaane لکھے likhe شعور shaoor غرور ghuroor
    مغرور maghroor خوب khoob سود sood ثبوت saboot عروج urooj دلاسے dilaase منہ munh تماشے tamaashe رقیب raqeeb کھوج khoj زخم zakhm تہمتیں tohmatein حور hoor
    فتور fitoor فطور fitoor سرہانہ sirhaana خودکش khudkush سرد sard عرض arz جادو jaadu بجے baje تمہی tumhi وجود wajood گلی gali گلیاں galiyan اگلے agle کردا karda
    کردے karde کردی kardi کیویں kivein کویں kivein وچھڑے vichhde واقف waaqif دوجے dooje پچھلے pichle دناں dinan یارا yaara چنگا changa ویلے vele رہندا rehnda
    کمائیاں kamaaiyan جاویں jaavein جاوے jaave آوے aave کہندے kehnde کہندی kehndi کہندا kehnda نبھاؤندا nibhaunda اکو ikko نئیوں naiyo چھاواں chaavan مست mast
    گاواں gaavan کملے kamle اوقات auqaat ورگی vargi ورگا varga لبھ labh ملدا milda ملدی mildi ویکھی vekhi ویکھیا vekheya رکھیا rakheya ڈیرے dere توڑیا todeya
    شروعات shuruaat جذبات jazbaat جزبات jazbaat جے je شک shak پچھ puch حق haq چلدے chalde ملن milan بچارے bichaare بہاراں bahaaran کھل khul چھپا chhupa چھپ chhup
    مقدر muqaddar راستا raasta راستہ raasta راستے raaste کھلے khule سبھی sabhi سدا sada زندگانی zindagaani مکمل mukammal مسلسل musalsal انتظار intezaar اختیار ikhtiyaar
    مسافر musaafir ظاہر zaahir فیصلہ faisla صحیح sahi حسیں haseen زمیں zameen مکاں makaan وہاں wahan آواز awaaz ہواواں hawaavan پیر pair بولے bole چھوٹے chote
    سماں samaan حوالے hawaale قاتل qaatil وعدے waade وعدہ waada وعدا waada تمھیں tumhein رشتے rishte رشتہ rishta نشانی nishaani مبتلا mubtala پرانے purane پرانا purana
    والوں walon خوشبو khushbu عاشقی aashiqui فالحال filhaal مسکراہٹ muskurahat چلوں chaloon ملوں miloon رکھوں rakhoon سنوں sunoon مولا maula گنہ gunah گناہ gunaah
    خاموش khaamosh خاموشی khaamoshi کوچ kooch گڈی gaddi جٹیے jattiye اڑیے adiye ندیا nadiya دلیلاں daleelan ارادے iraade ہنیری haneri دسے disse والحمد walhamdu للہ lillah
    ہوکے hoke ملے mile پڑھ padh بیچ beech نیند neend سانس saans سانسیں saansein سانسوں saanson پیسہ paisa پیسے paise ایمان imaan یقین yaqeen بیان bayaan ابھی abhi
    اٹھا utha اٹھے uthe گرا gira چھو chhoo چھوٹا chhota ادھار udhaar امید umeed الگ alag اتر utar اداؤں adaaon کھولے khole گھومے ghoome گھوم ghoom جھومے jhoome
    """.trim().split(Regex("\\s+")).chunked(2).associate { (urdu, latin) -> urdu to latin }
}
