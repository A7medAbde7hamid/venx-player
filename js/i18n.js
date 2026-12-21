// Venx — one rule for language: the app speaks Arabic to Ahmed, and every word
// that is not a track, artist, folder or format name comes from here. English
// stays available as a switch for anyone who prefers it.
import { getSettings, setSettings } from './db.js';

const STR = {
  ar: {
    diagPlayTime: 'التشغيل: {service} مللي للخدمة، {total} مللي للصوت',
    searchKicker: 'دوّر',
    favouritesKicker: 'اختياراتك',
    favouritesEmpty: 'دوس على القلب جنب أي أغنية تحبها تفضل هنا.',
    catTryPop: 'بوب عربي',
    catTryRap: 'راب',
    catTryClassic: 'كلاسيك',
    catTryQuran: 'قرآن',
    catTryPiano: 'بيانو',
    libraryKicker: 'مكتبتك',
    searchEmptyTitle: 'دوّر في مكتبتك',
    searchEmptyNote: 'كل حاجة بتتقارن على الجهاز، وانت بتكتب. الأسماء والفنانين والألبومات والمجلدات.',
    searchEmptyCatalog: 'جرّب الكتالوج',
    arabic: 'العربية',
    close: 'إغلاق',
    queue: 'قائمة الانتظار',
    sleepEndOfTrack: 'آخر الأغنية',
    incomingImporting: 'بيستورد الملف…',
    incomingFailed: 'الملف مجاش كامل، جرّب تاني.',
    open: 'فتح',
    remove: 'إزالة',
    playlists: 'قوائم التشغيل',
    newPlaylist: 'قائمة جديدة',
    localOnly: 'مكتبتك مش بتطلع من التليفون',
    dropHint: 'اسحب مجلد أو ملفات صوت عشان تضيفها',
    fillTags: 'املا الأسماء الناقصة', fillTagsHint: 'بياخد اسم الفنان والألبوم من المجلدات وأسماء الملفات، وبيملا الفراغ بس.',
    fillTagsCount: (n) => `${n} أغنية ناقصة بيانات. ده اللي هيتغيّر:`,
    fillTagsSafety: 'الحقول اللي فيها بيانات بالفعل مش هتتغيّر، والتغيير كله بيترجع بضغطة واحدة.',
    fillTagsGo: (n) => `طبّق على ${n} أغنية`, fillTagsDone: (n) => `اتغيّر ${n} أغنية`,
    fillTagsNone: 'مفيش فراغات تتغيّر',
    undoTags: 'رجّع التغيير', undoTagsLine: (n) => `آخر تغيير: ${n} أغنية`, undoTagsDone: (n) => `اترجّع ${n} أغنية`,
    justAdded: 'اتضاف جديد',
    library: 'المكتبة',
    queueLabel: 'قائمة التشغيل', lyricsLabel: 'الكلمات', nothingPlaying: 'مفيش حاجة بتشتغل',
    recent: 'اتسمعت قريب',
    favourites: 'المفضلة',
    search: 'بحث',
    settings: 'الإعدادات',
    tracks: 'الأغاني',
    songs: 'الأغاني',
    albums: 'الألبومات',
    artists: 'الفنّانين',
    genres: 'الأنواع',
    folders: 'المجلدات',
    appearance: 'الشكل',
    playback: 'التشغيل',
    libraryGroup: 'المكتبة',
    about: 'عن التطبيق',
    language: 'اللغة',
    languageHint: 'لغة التطبيق كلها',
    theme: 'الثيم',
    seekControl: 'شريط التقديم',
    seekHint: '{n} أشكال، كلها تتسحب',
    layout: 'شكل شاشة التشغيل',
    motion: 'حركة أثناء التشغيل',
    motionHint: 'الغلاف بيتحرك ببطء شديد وهو شغال، وبيقف أول ما توقف.',
    accent: 'اللون',
    accentArt: 'من الغلاف',
    accentTheme: 'لون الثيم',
    demoLibrary: 'مكتبة تجريبية',
    withArtwork: '{n} بكفر',
    accentBlue: 'أزرق',
    accentBrass: 'نحاسي',
    accentRose: 'وردي',
    accentMoss: 'أخضر طحلبي',
    accentIce: 'ثلجي',
    accentClay: 'طيني',
    srcNative: 'مكتبة أندرويد',
    srcFolder: 'مجلد متصل',
    srcPicked: 'ملفات مختارة',
    setNameUntagged: 'تسمية الألبومات الناقصة',
    setUntaggedCount: '{n} أغنية من غير اسم ألبوم',
    setAddFolder: 'إضافة مجلد',
    setAddFolderNote: 'وجّه Venx لمجلد تاني',
    setPickFiles: 'اختيار ملفات',
    setPickFilesNote: 'اختار ملفات من أي مكان',
    setEqualiser: 'إيكولايزر',
    setEqualiserNote: 'خمس نطاقات، محفوظة لكل جهاز',
    setSpeed: 'سرعة التشغيل',
    setSpeedNote: 'بتتطبق على كل حاجة بتشغلها',
    setSleep: 'مؤقت النوم',
    setSleepNote: 'وقّف بعد وقت محدد أو آخر الأغنية',
    setClearLibrary: 'مسح المكتبة',
    setClearLibraryNote: 'امسح الفهرس. ملفاتك مش هتتأثر.',
    setAboutTagline: 'مشغل موسيقى محلي. اتعمل لأحمد.',
    setPrivacyTitle: 'مفيش حاجة بتخرج من الجهاز',
    setPrivacyNote: 'من غير حساب ولا تحليلات ولا إعلانات. بيتصل بالشبكة بس للكلمات والكفرات والبحث، وفحص التحديث، ونقل الواي فاي اللي بتبدأه بنفسك.',
    endOfTrack: 'آخر الأغنية',
    on: 'مفعّل',
    accentFixed: 'أو لون ثابت',
    accentArtHint: 'اللون بيتبع غلاف اللي شغال. والخلفية دايمًا بتتبعه.',
    deviceCheck: 'فحص الجهاز',
    deviceHint: 'اللي أندرويد شايفه: الصلاحية، صفوف الميديا، خدمة التشغيل',
    lastCrash: 'آخر كراش',
    lastCrashHint: 'التقرير من آخر مرة التطبيق قفل لوحده',
    clearLibrary: 'امسح المكتبة',
    clearLibraryHint: 'بينسى الفهرس. ملفاتك متتمسحش.',
    nothingPlaying: 'مفيش حاجة شغالة',
    playingFrom: 'بيتشغل من',
    recentlyPlayed: 'اتسمعت قريب',
    madeForYou: 'معمولة لك',
    seeAll: 'شوف الكل',
    all: 'الكل',
    noAlbum: 'من غير ألبوم',
    noCover: 'من غير غلاف',
    stats: (n, a, d) => `${n} أغنية · ${a} ألبوم · ${d}`,
    mixNewWeek: 'جديد الأسبوع ده', mixNewWeekSub: 'اللي اتضاف آخر ٧ أيام',
    mixSimilar: 'زي اللي شغال', mixSimilarSub: (who) => `من نفس ${who || 'النوع'}`,
    mixRepeat: 'بتتكرر', mixRepeatSub: 'أكتر حاجة بتسمعها',
    mixRecent: 'اتضافت قريب', mixRecentSub: 'أحدث الملفات هنا',
    mixShuffle: 'شفل النهاردة', mixShuffleSub: 'اختيار جديد كل يوم',
    mixForgotten: 'من زمان ما سمعتهاش', mixForgottenSub: 'أكتر من تلات أسابيع',
    addedTracks: (n) => `اتضاف ${n} أغنية`,
    addedDevice: (n) => `اتضاف ${n} أغنية من التليفون`, libraryUpToDate: 'المكتبة محدّثة بالفعل',
    refreshed: (n) => `اتحدّث ${n} أغنية`,
    diagHelp: 'لو الفحص ملقاش حاجة، mediaRows بتقول إذا كان أندرويد نفسه مفهرس أي صوت. وwithCover بتقول كام ملف عنده غلاف اتقرا.',
    driveFetching: 'بجيب الملف من درايف…',
    driveNotShared: 'اللينك ده مش متاح للكل. في درايف: شارك ← أي حد عنده اللينك، وبعدها جرّب تاني.',
    addFromLink: 'ضيف من لينك', addFromLinkHint: 'الصق لينك ملف صوت، والتطبيق ينزّله مكتبتك.',
    linkPlaceholder: 'https://…', linkAdd: 'نزّل', tLinkBad: 'اللينك مش ملف صوت', tLinkFail: (e) => `التنزيل فشل: ${e}`,
    tLinkDone: (n) => `اتضاف ${n} من اللينك`,
    rootFolder: 'من غير مجلد',
    selectMode: 'اختيار متعدد', selectHint: 'اختار الأغاني اللي عايز تعدّلها',
    selectedCount: (n) => `${n} مختارة`, editSelected: 'عدّل البيانات', cancelSelect: 'إلغاء',
    bulkArtist: 'الفنان', bulkAlbum: 'الألبوم', bulkApply: 'طبّق على المختارة',
    bulkDone: (n) => `اتعدّل ${n} أغنية`,
    bulkCover: 'الغلاف', bulkCoverSearch: 'دوّر على غلاف', bulkCoverUse: 'استخدم الغلاف ده',
    bulkCoverDone: (n) => `الغلاف اتغيّر لـ ${n} أغنية`, selectAll: 'اختار الكل',

    archiveTitle: 'ملفات كاملة مجانية · إنترنت أرشيف', archiveHint: 'مجموعات مجانية مسموح تنزيلها كملفات كاملة.',
    archiveDownload: 'نزّل', archiveNone: 'مفيش ملف صوت في الحتة دي',
    catalogTitle: 'دوّر في الكتالوج', catalogHint: 'بحث واحد في أكتر من مصدر. كل نتيجة مكتوب جاية منين، وهل هي بريفيو ٣٠ ثانية ولا ملف كامل ينفع تنزيله.',
    catalogPlaceholder: 'اسم الأغنية أو الفنان', catalogSearch: 'دوّر', catalogEmpty: 'اكتب اسم حاجة وابدأ البحث.',
    catalogNoResults: 'مفيش نتايج للاسم ده', previewPlay: 'اسمع ٣٠ ثانية', previewPlayFull: 'اسمع', previewStop: 'وقف', previewFailed: 'التراك ده مقدرش يتشغل من مصدره.', catTranslitNote: 'مفيش نتايج بالكتابة دي. اللي تحت ده من "{as}"، الكتابة اللاتيني للاسم اللي كتبته.', catSpokenNote: 'كلام متسجل من LibriVox - كتب صوتية ملك عام، مش أغاني.',
    previewOnly: 'بريفيو ٣٠ ثانية بس', catalogSource: 'من كتالوج عام',
    catFullFile: 'ملف كامل', catFromCatalog: 'من الكتالوج', catLooking: 'بيدوّر…',
    ytSection: 'من يوتيوب', ytLooking: 'بيدوّر في يوتيوب…', ytNone: 'يوتيوب مرجّعش حاجة', ytFailed: 'يوتيوب مش راضي يرد', ytGet: 'نزّل', ytWorking: 'بينزّل…', ytSaved: 'نزلت في المكتبة', ytFailedFile: 'مفيش موقع نزّل الملف', ytNoNet: 'النت مش واصل',
    ytTrying: (i, n, site) => `بنجرّب ${site} (${i}/${n})…`, ytFallbackOpened: 'المواقع رفضت الطلب — فتحناها في المتصفح، نزّل الملف وارجع شاركه هنا',
    ytRetry: 'افتح تاني', ytSavedShort: 'نزلت', ytInBrowser: 'اتفتحت في المتصفح — نزّل الملف وارجع شاركه هنا', ytNoBrowser: 'مفيش متصفح على الجهاز', ytRefused: 'المواقع رفضت الطلب — مش مشكلة في تليفونك ولا في النت',
    catNoteMixed: '{full} ملف كامل من {total} نتيجة. الباقي بريفيو ٣٠ ثانية.', catNoAnswer: 'الكتالوج ما ردش. نتايج مكتبتك فوق كاملة.',
    downloadedTo: 'اتنزّلت واتحفظت في {where}.', pickPlaylistNow: 'تحب تضيفها في أنهي بلاي ليست؟', statHoursListened: 'وقت السماع', spanHourShort: 'س', spanMinShort: 'د', smartNeedsRule: 'اختار شرط واحد على الأقل، وإلا البلاي ليست هتطلع فاضية.', ruleNoRules: 'من غير شروط',
    clearHistory: 'امسح تاريخ السماع', clearHistoryHint: 'مرات التشغيل ووقت السماع يرجعوا صفر. المكتبة والأغاني ما بتتأثرش.',
    clearHistoryAsk: 'هيمسح مرات التشغيل ووقت السماع كلهم، ومش هيرجعوا تاني. تحليل الشهور اللي فاتت بيفضل موجود. نكمل؟',
    clearHistoryDone: 'اتمسح. {n} أغنية رجعت صفر.', pastMonths: 'الشهور اللي فاتت',
    reportLine: '{plays} تشغيل · {tracks} أغنية · {span}', monthRolled: 'الشهر اللي فات اتحفظ تحليله وبدأنا عد جديد.',
    recapTitle: 'ملخص الشهر', stKicker: 'شهرك في Venx', stIntro: 'اللي جاي كله من وقت سمعته فعلًا، مش من طول مكتبتك.', stTimeKicker: 'وقت السماع', stTimeLine: 'محسوب من اللي اتشغل فعلًا. الإيقاف والتنقّل مش وقت سماع.', stPlaysKicker: 'التشغيل', stPlaysLine: 'التشغيل بيتحسب بعد ما تسمع فعلًا، مش أول ما تفتح الأغنية.', stTrackKicker: 'أغنية الشهر', stArtistsKicker: 'فناني الشهر', stPerDay: 'يعني حوالي {n} دقيقة في اليوم.', stTap: 'دوس في أي حتة تكمل', stAgain: 'من الأول', recapOpen: 'شوف ملخص الشهر ده', recapKicker: 'ملخصك · {month}',
    recapSub: 'وقت سماع متقاس فعليًا، مش طول المكتبة', recapPlays: 'تشغيل', recapTracks: 'أغنية',
    recapTopTracks: 'أكتر ٣ أغاني', recapTopArtists: 'أكتر ٣ فنانين', recapHour: 'ساعة', recapMinute: 'دقيقة',
    recapFoot: 'من Venx · الأرقام من تشغيل حصل فعلًا', recapThin: 'الشهر ده فيه بيانات قليلة، فبنعرض اللي اتقاس بس.',
    recapLive: '{month} لسه ماشي، والأرقام بتتحدث أول بأول.', recapCopy: 'انسخ الأرقام',
    recapCopied: 'الأرقام اتنسخت.', recapMissing: 'مفيش ملخص للشهر ده', recapMissingHint: 'الملخصات بتتحفظ أول كل شهر.', statsLibraryLine: 'مكتبتك فيها {tracks} أغنية · {span} موسيقى.', statsNotTimed: 'وقت السماع بيتقاس من النسخة دي. التشغيلات القديمة محفوظة، بس مدة سماعها ما اتقاستش، فمفيش رقم صادق ليها.', catFrom: 'من', catFilterAll: 'كل النتايج', catFilterFull: 'تنزيل كامل بس', catNoFull: 'مفيش ملف كامل للبحث ده. كل النتايج هنا بريفيو ٣٠ ثانية.', catSourceDown: 'مصدر مش رد: {sources}. الباقي ظاهر.',
    wifiImported: (n) => `اتضافت ${n} أغنية من الكمبيوتر`, wifiCode: 'الكود',
    wifiTitle: 'نقل من الكمبيوتر', wifiHint: 'افتح العنوان ده في متصفح الكمبيوتر، والملفات تدخل مكتبتك على طول.',
    wifiStart: 'ابدأ', wifiStop: 'أوقف', wifiRunning: 'شغال', wifiStopped: 'متوقف',
    wifiOpenWarn: 'الشبكة دي مفتوحة، ومش مضمونة. النقل مش مشفّر، فأي حد على نفس الشبكة ممكن يشوف الملفات وهي ماشية. لو مش واثق في الشبكة، استنى لحد ما تبقى على شبكة بيتك.',
    wifiVpnWarn: 'في VPN شغّال. النقل مش مشفّر، فالأفضل تقفله قبل ما تبدأ لو الشبكة مش شبكتك.',
    wifiStartAnyway: 'ابدأ على أي حال',
    wifiNote: 'المتصفح بيقفل لما تسيب الشاشة دي، ومفيش حاجة بتطلع من شبكتك.',
    wifiReceived: (n) => `اتنقل ${n} ملف`, wifiUnavailable: 'النقل بالواي فاي على التليفون بس',
    autoPlay: 'شغّل لما أوصّل', autoPlayHint: 'اختيارك لكل نوع: سماعات، بلوتوث. مقفول افتراضيًا.',
    autoPlayWired: 'سماعات سلكية', autoPlayBluetooth: 'بلوتوث', autoPlayOff: 'مقفول',
    autoPlayBtWhy: 'هيطلب إذن البلوتوث، وبعدها التشغيل يشتغل والتطبيق مقفول كمان.',
    autoPlayBtLimited: 'من غير الإذن، التشغيل بالبلوتوث بيشتغل بس والتطبيق مفتوح.',
    shareStory: 'شير كصورة', shareStoryDone: 'الصورة جاهزة', shareStoryFail: 'مقدرتش أعمل الصورة',
    fallbackPlaying: 'بيشتغل من المشغل الاحتياطي', sleepEnded: 'مؤقت النوم خلص. الموسيقى وقفت.',
    lyrKeptOld: 'مفيش نتايج للاسم ده، سبت الكلمات اللي كانت',
    lyrStillNone: 'لسه مفيش نتايج للاسم ده', lyrAllTimed: 'كل سطر ليه وقت بالفعل',
    lyrNoTimes: 'لسه مفيش أوقات متحددة', lyrTimingSaved: 'التوقيت اتحفظ للأغنية دي',
    lyrByLine: 'دوّر بسطر',
  lyrLineTitle: 'دوّر على الكلمات بسطر',
  lyrLinePlaceholder: 'سطر فاكره',
  lyrLineSearch: 'دوّر',
  lyrLineTooShort: 'اكتب كلمتين تلاتة كمان من السطر.',
  lyrLineOff: 'البحث أونلاين مقفول. شغّله من الإعدادات والبحث يقدر يستخدم النت.',
  lyrLineNone: 'ملقيتش حاجة بالسطر ده. جرّب سطر أقصر أو كلمات تانية.',
  lyrLineFailed: 'البحث مش موصل. اتأكد من الاتصال وجرّب تاني.',
  lyrLineHit: 'فيه السطر بتاعك',
  lyrLineMaybe: 'مفيهوش السطر بتاعك',
  lyrLineUse: 'استخدمها للأغنية دي',
  lyrLineSaved: 'الكلمات اتحفظت',
  lyrLineTimed: 'موقّتة',
  lyrLinePlain: 'نص عادي',
  lyrLineFoundBy: 'اتلقت بسطر',
  lyrLineSearching: 'بيدوّر…',
  lyrTranslate: 'ترجم',
  lyrShowOriginal: 'وريني الأصل',
  lyrTranslateOff: 'البحث أونلاين مقفول، فالترجمة مقفولة كمان. شغّله من الإعدادات.',
  lyrTranslateFail: 'الترجمة مجابتش نتيجة. اتأكد من الاتصال وجرّب تاني.',
  lyrTranslatedBy: 'مترجمة',

  lyrLineNoUse: 'النتيجة دي مفيهاش كلمات تتحفظ.',
  lyrLineCount: '{n} نتيجة',
  loadLrc: 'افتح ملف .lrc', lrcLoaded: 'الكلمات اتقرت من الملف', lrcBad: 'الملف ده مش .lrc مقروء',
    mergeArtist: 'دمج الفنان ده مع فنان تاني', mergeArtistHint: 'اختار الفنان اللي عايز تحوّل الأغاني له.',
    mergeInto: 'ادمج هنا', mergedCount: (n) => `اتغيّر ${n} أغنية`,
    duplicates: 'الأغاني المكررة', duplicatesHint: 'نفس الأغنية موجودة أكتر من مرة.',
    dupNone: 'مفيش أغاني مكررة', dupCount: (n) => `${n} نسخة`, dupKeep: 'سيب واحدة وامسح الباقي',
    dupDone: (n) => `اتمسح ${n} نسخة زيادة`, dupOpen: 'بص على المكرر',
    backup: 'نسخة احتياطية', backupHint: 'ملف واحد فيه بيانات الأغاني والمفضلة والقوايم والإعدادات. من غير صوت ومن غير أغلفة: دول بيفضلوا على التليفون أو بيتولّدوا منه.',
    restore: 'استرجع من نسخة', restoreHint: 'بيقرا ملف النسخة ويطبّق اللي فيه على مكتبتك.',
    restoreConfirm: (n, m) => `هيتعدّل ${n} أغنية${m ? `، و${m} مش موجودة` : ''}. تحب نكمّل؟`,
    restoreDone: (n) => `اتطبّق على ${n} أغنية`, restoreBad: 'الملف ده مش نسخة فينكس',
    backupDone: 'النسخة اتنزّلت',
    normalise: 'سوّي مستوى الصوت', normaliseHint: 'الأغاني الهادية تتعلّى والعالية تتوطّى، على حسب قياس كل ملف.',
    analyseAudio: 'قياس صوت المكتبة', analyseHint: 'بيقيس كل أغنية مرة واحدة وبيحفظ النتيجة، بعد كده التسوية تشتغل.',
    analyseStart: (n) => `بيقيس ${n} أغنية…`, analyseDone: (d, f) => `اتقاس ${d} أغنية${f ? `، ${f} فشل` : ''}`,
    analyseNone: 'كل الأغاني اتقاست بالفعل',
    analyseProgress: (d, t, pct) => `اتقاس ${d} من ${t} (${pct}%)`,
    analysePaused: 'متوقف مؤقتًا', analyseResume: 'كمّل', analysePause: 'وقف مؤقتًا',
    analyseBattery: 'اتوقف عشان البطارية ضعيفة. اشحنه وكمّل.',
    analyseFinished: (d, f) => (f ? `اتقدر ${d} وفشل ${f}` : `اتقاس ${d} من ${d}`), analyseUnavailable: 'القياس بيشتغل على التليفون بس',
    queueLabel: 'قائمة التشغيل', lyricsLabel: 'الكلمات',
    coverJobStart: 'هات الأغلفة الناقصة', coverJobHint: 'بيدوّر على غلاف لكل أغنية من غير غلاف وبيحفظه. شغال في الخلفية.',
    coverJobProgress: (f, total, pct) => `اتجاب ${f} من ${total} (${pct}%)`,
    coverJobPaused: 'متوقف مؤقتًا', coverJobBattery: 'اتوقف عشان البطارية. اشحنه وكمّل.',
    coverJobDone: (f, m) => (m ? `اتجاب ${f} غلاف وفشل ${m}` : `اتجاب ${f} غلاف`),
    coverJobNone: 'كل أغنية عندها غلاف بالفعل',
    refreshLib: 'حدّث المكتبة', refreshLibHint: 'بيدوّر على الملفات الجديدة في المجلدات اللي سمحت بيها ويضيفها. مش بيمسح حاجة.',
    refreshAdded: (n) => (n ? `اتضافت ${n} أغنية جديدة` : 'مفيش حاجة جديدة'),
    refreshMissing: (n) => `${n} ملف مش موجودين دلوقتي (مفيش حاجة اتشالت)`.replace('${n}', n),
    hideCalls: 'إخفاء المكالمات',
    wifiReceived: (n) => `${n} file(s) received`, wifiUnavailable: 'Wi-Fi transfer runs on the phone only',
    autoPlay: 'Start on connect', autoPlayHint: 'Your choice for each kind: headphones, Bluetooth. Off by default.',
    autoPlayWired: 'Wired headphones', autoPlayBluetooth: 'Bluetooth', autoPlayOff: 'Off',
    autoPlayBtWhy: 'Asks for Bluetooth permission, so resume works with the app closed too.',
    autoPlayBtLimited: 'Without the permission, Bluetooth resume works only while the app is open.',
    shareStory: 'Share as an image', shareStoryDone: 'Image ready', shareStoryFail: 'Could not make the image',
    fallbackPlaying: 'Playing through the fallback player', sleepEnded: 'Sleep timer ended. Music stopped.',
    lyrKeptOld: 'Nothing found for that name, kept the lyrics you had',
    lyrStillNone: 'Still nothing found for that name', lyrAllTimed: 'Every line has a time',
    lyrNoTimes: 'No times set yet', lyrTimingSaved: 'Timing saved for this track',
    loadLrc: 'Open an .lrc file', lrcLoaded: 'Lyrics read from the file', lrcBad: 'That file is not a readable .lrc',
    mergeArtist: 'Merge this artist into another', mergeArtistHint: 'Pick the artist these tracks should move to.',
    mergeInto: 'Merge here', mergedCount: (n) => `Changed ${n} tracks`,
    duplicates: 'Duplicate tracks', duplicatesHint: 'The same song appearing more than once.',
    dupNone: 'No duplicates', dupCount: (n) => `${n} copies`, dupKeep: 'Keep one, remove the rest',
    dupDone: (n) => `Removed ${n} extra copies`, dupOpen: 'Show duplicates',
    backup: 'Back up', backupHint: 'One file with your track info, favourites, playlists and settings. No audio and no covers: those stay on the phone or are rebuilt from it.',
    restore: 'Restore from a backup', restoreHint: 'Reads a backup file and applies it to your library.',
    restoreConfirm: (n, m) => `This will update ${n} tracks${m ? `, and ${m} are not in the library` : ''}. Continue?`,
    restoreDone: (n) => `Applied to ${n} tracks`, restoreBad: 'That file is not a Venx backup',
    backupDone: 'Backup downloaded',
    normalise: 'Even out the volume', normaliseHint: 'Quiet tracks come up and loud ones come down, from a measurement of each file.',
    analyseAudio: 'Measure the library', analyseHint: 'Measures each track once and keeps the result, so evening out has something to work from.',
    analyseStart: (n) => `Measuring ${n} tracks…`, analyseDone: (d, f) => `Measured ${d}${f ? `, ${f} failed` : ''}`,
    analyseNone: 'Every track is already measured',
    analyseProgress: (d, t, pct) => `Measured ${d} of ${t} (${pct}%)`,
    analysePaused: 'Paused', analyseResume: 'Resume', analysePause: 'Pause',
    analyseBattery: 'Stopped because the battery is low. Charge it and resume.',
    analyseFinished: (d, f) => (f ? `Measured ${d}, ${f} failed` : `Measured ${d} of ${d}`), analyseUnavailable: 'Measuring runs on the phone only',
    refreshLib: 'Refresh library', refreshLibHint: 'Looks for new files in the folders you already allowed and adds them. Nothing is removed.',
    refreshAdded: (n) => (n ? `Added ${n} new track(s)` : 'Nothing new'),
    fetchCovers: 'Fetch missing covers', fetchCoversHint: 'Looks up a cover for every track that has none, and writes it only where nothing exists.',
    clearCovers: 'Remove fetched covers', clearCoversHint: 'Removes only the covers the app fetched. Yours are untouched.',
    tCoversStart: (n) => `Looking up ${n} covers…`, tCoversDone: (f, m) => `Fetched ${f} covers${m ? `, ${m} not found` : ''}`,
    tCoversCleared: (n) => `Removed ${n} covers`, tNoMissingCovers: 'Every track already has a cover',
    hideCallsHint: 'They stay out of the library and the mixes. Bring them back here any time.',
    tScanning: 'Scanning this device…', tReadingFolder: 'Reading folder…', tNoAudioFolder: 'No audio files in that folder',
    tReadingFiles: 'Reading files…', tSourceRemoved: 'Source removed', tLibraryCleared: 'Library cleared',
    tPlaylistCreated: 'Playlist created', tNothingImported: 'Nothing imported. Check the device check row in Settings.',
    tCrashCleared: 'Crash log cleared', tReconnected: 'Library reconnected', tDemoMissing: 'Demo library unavailable',
    tPlayingNext: 'Playing next', tRemovedFromLibrary: 'Removed from library', tAddedToPlaylist: 'Added to playlist',
    tAlbumQueued: 'Album queued', tCoverFailed: 'That cover could not be downloaded',
    tNoAudioSelection: 'No audio files in that selection', tNoAccess: 'Access to your music was not granted',
    tNoAudioPhone: "No audio files found in this phone's media library",
    sheetNowPlaying: 'اللي شغال', sheetAddPlaylist: 'ضيف لقائمة', sheetSpeed: 'سرعة التشغيل',
    sheetSleep: 'مؤقت النوم', sheetSort: 'ترتيب الأغاني', sheetEdit: 'تعديل البيانات',
    sheetEqualiser: 'الإيكولايزر', sheetAddMusic: 'ضيف موسيقى', sheetQueue: 'قائمة الانتظار',
    emptyNothing: 'مفيش حاجة هنا', emptyNoMatches: 'مفيش نتايج',
    emptyNoMatchesBody: (q) => `مفيش حاجة في مكتبتك اسمها “${q}”.`,
    emptyNothingQueued: 'مفيش حاجة في القائمة.',
    emptyAlbum: 'الألبوم مش موجود', emptyArtist: 'الفنّان مش موجود',
    emptyFolder: 'المجلد مش موجود', emptyPlaylist: 'القائمة مش موجودة',
    emptyRecent: 'لسه مسمعتش حاجة. ابدأ حاجة.',
    themeInk: 'حبري', themeAmoled: 'أسود', themePorcelain: 'ورقي', themeDune: 'صحراوي', themeTide: 'مد', themeAuto: 'تلقائي',
    layoutLabel: 'شكل شاشة التشغيل', layoutCover: 'غلاف', layoutConsole: 'كونسول',
    seekRing: 'حلقة', seekArc: 'قوس', seekWave: 'موجة', seekSegments: 'بلوكات', seekBar: 'شريط', seekTape: 'شريط بيتحرك',
  },
  en: {
    diagPlayTime: 'Play: {service} ms to the service, {total} ms to sound',
    searchKicker: 'Find',
    favouritesKicker: 'Your picks',
    favouritesEmpty: 'Tap the heart on a track to keep it here.',
    catTryPop: 'Arabic pop',
    catTryRap: 'Rap',
    catTryClassic: 'Classic',
    catTryQuran: 'Quran',
    catTryPiano: 'Piano',
    libraryKicker: 'Your library',
    searchEmptyTitle: 'Search your library',
    searchEmptyNote: 'Everything is matched on this device, as you type. Titles, artists, albums, folders.',
    searchEmptyCatalog: 'Try the catalog',
    arabic: 'Arabic',
    close: 'Close',
    queue: 'Queue',
    sleepEndOfTrack: 'End of track',
    incomingImporting: 'Importing the file…',
    incomingFailed: 'The file did not arrive complete. Try again.',
    open: 'Open',
    remove: 'Remove',
    hideCalls: 'Hide calls',
    hideCallsHint: 'They stay out of the library and the mixes. Bring them back here any time.',
    analyseAudio: "Measure the library",
    analyseBattery: "Stopped for low battery. Charge it and resume.",
    analyseFinished: (d, f) => (f ? `analysed ${d} and failed ${f}` : `analysed ${d}`),
    analyseNone: "Every track is already measured",
    analysePaused: "Paused",
    analyseProgress: (d, t, pct) => `measured ${d} of ${t} (${pct}%)`,
    analyseStart: (n) => `measuring ${n} tracks…`,
    autoPlay: "Start on connect",
    autoPlayBtLimited: "Without the permission, Bluetooth resume works only while the app is open.",
    autoPlayBtWhy: "Asks for Bluetooth permission, so resume works with the app closed too.",
    autoPlayWired: "Wired headphones",
    backup: "Back up the library",
    backupDone: "Backup saved",
    dropHint: "Drop a folder or audio files to add them",
    dupDone: (n) => `removed ${n} duplicate(s)`,
    dupNone: "No duplicates found",
    duplicates: "Duplicate tracks",
    fallbackPlaying: "Playing the file from your device",
    lyrByLine: 'Find by a line',
  lyrLineTitle: 'Find lyrics by a line',
  lyrLinePlaceholder: 'A line you remember',
  lyrLineSearch: 'Search',
  lyrLineTooShort: 'Type a few more words of the line.',
  lyrLineOff: 'Online lookups are off. Turn them on in Settings and the search can use the internet.',
  lyrLineNone: 'Nothing found for that line. Try a shorter line, or different words.',
  lyrLineFailed: 'The search could not be reached. Check the connection and try again.',
  lyrLineHit: 'contains your line',
  lyrLineMaybe: 'does not contain your line',
  lyrLineUse: 'Use for this track',
  lyrLineSaved: 'Lyrics saved',
  lyrLineTimed: 'timed',
  lyrLinePlain: 'plain text',
  lyrLineFoundBy: 'found by a line',
  lyrLineSearching: 'Searching…',
  lyrTranslate: 'Translate',
  lyrShowOriginal: 'Show original',
  lyrTranslateOff: 'Online lookups are off, so translation is off too. Turn it on in Settings.',
  lyrTranslateFail: 'The translation could not be fetched. Check the connection and try again.',
  lyrTranslatedBy: 'translated',

  lyrLineNoUse: 'That result had no lyrics to use.',
  lyrLineCount: '{n} results',
  loadLrc: "Open an .lrc file",
    localOnly: "Your library never leaves this device",
    lyrKeptOld: "Kept the lyrics already saved",
    lyrNoTimes: "Those lyrics have no timings",
    lyrStillNone: "Still no lyrics for this track",
    mergeArtist: "Merge this artist into another",
    mergeInto: "Merge here",
    mixNewWeek: "New this week",
    mixSimilar: "Similar to what you play",
    newPlaylist: "New playlist",
    normalise: "Even out the volume",
    playlists: "Playlists",
    refreshAdded: (n) => `Added ${n} new track(s)`,
    refreshLib: "Refresh library",
    refreshMissing: (n) => `${n} file(s) not found right now (nothing removed)`,
    restore: "Restore a backup",
    restoreConfirm: "Replace the library with this backup?",
    restoreDone: "Library restored",
    shareStory: "Share as a story image",
    wifiImported: (n) => `Added ${n} track(s) from your computer`,
    wifiNote: "Files land in your library with their tags. Nothing leaves your network.",
    wifiReceived: (n) => `received ${n} file(s)`,
    wifiStart: "Start",
    wifiOpenWarn: 'This network is open, so it is not private. The transfer is not encrypted, and anyone on the same network can read the files while they travel. If you are not sure about this network, wait until you are on your own.',
    wifiVpnWarn: 'A VPN is running. The transfer is not encrypted, so it is worth turning it off first if this is not your own network.',
    wifiStartAnyway: 'Start anyway',
    wifiTitle: "Transfer from a computer",
    coverJobStart: 'Fetch missing covers', coverJobHint: 'Looks up a cover for every track that has none and saves it. Runs in the background.',
    coverJobProgress: (f, total, pct) => `${f} of ${total} (${pct}%)`,
    coverJobPaused: 'Paused', coverJobBattery: 'Stopped for low battery. Charge it and resume.',
    coverJobDone: (f, m) => (m ? `Fetched ${f} covers, ${m} failed` : `Fetched ${f} covers`),
    coverJobNone: 'Every track already has a cover',
    fillTags: 'Fill missing tags', fillTagsHint: 'Takes artist and album from folders and file names, and fills blanks only.',
    fillTagsCount: (n) => `${n} tracks are missing details. This is what will change:`,
    fillTagsSafety: 'Fields that already have a value are never touched, and the whole change can be undone in one tap.',
    fillTagsGo: (n) => `Apply to ${n} tracks`, fillTagsDone: (n) => `Changed ${n} tracks`,
    fillTagsNone: 'Nothing is blank',
    undoTags: 'Undo the last fill', undoTagsLine: (n) => `last change: ${n} tracks`, undoTagsDone: (n) => `Restored ${n} tracks`,
    justAdded: 'Just added',
    library: 'Library',
    queueLabel: 'Queue', lyricsLabel: 'Lyrics', nothingPlaying: 'Nothing playing',
    recent: 'Recently played',
    favourites: 'Favourites',
    search: 'Search',
    settings: 'Settings',
    tracks: 'Tracks',
    songs: 'Tracks',
    albums: 'Albums',
    artists: 'Artists',
    genres: 'Genres',
    folders: 'Folders',
    appearance: 'Appearance',
    playback: 'Playback',
    libraryGroup: 'Library',
    about: 'About',
    language: 'Language',
    languageHint: 'The language of the whole app',
    theme: 'Theme',
    seekControl: 'Seek control',
    seekHint: '{n} shapes, all draggable',
    layout: 'Now playing layout',
    motion: 'Motion while playing',
    motionHint: 'The cover drifts very slowly while a track plays. It stops the moment you pause.',
    accent: 'Accent',
    accentArt: 'From the cover',
    accentTheme: 'Theme colour',
    demoLibrary: 'Demo library',
    withArtwork: '{n} with artwork',
    accentBlue: 'Blue',
    accentBrass: 'Brass',
    accentRose: 'Rose',
    accentMoss: 'Moss',
    accentIce: 'Ice',
    accentClay: 'Clay',
    srcNative: 'Android media library',
    srcFolder: 'Connected folder',
    srcPicked: 'Picked files',
    setNameUntagged: 'Name untagged albums',
    setUntaggedCount: '{n} tracks have no album name yet',
    setAddFolder: 'Add a folder',
    setAddFolderNote: 'Point Venx at another folder',
    setPickFiles: 'Pick files',
    setPickFilesNote: 'Choose individual files from anywhere',
    setEqualiser: 'Equaliser',
    setEqualiserNote: 'Five bands, saved per device',
    setSpeed: 'Playback speed',
    setSpeedNote: 'Applies to everything you play',
    setSleep: 'Sleep timer',
    setSleepNote: 'Stop after a set time or at the end of a track',
    setClearLibrary: 'Clear library',
    setClearLibraryNote: 'Forget the index. Your files are untouched.',
    setAboutTagline: 'Local-first music player. Built for Ahmed.',
    setPrivacyTitle: 'Nothing leaves this device',
    setPrivacyNote: 'No account, no analytics, no ads. It uses the network only for lyrics, cover and catalog lookup, the update check, and the Wi-Fi transfer you start yourself.',
    endOfTrack: 'End of track',
    on: 'On',
    accentFixed: 'Or a fixed colour',
    accentArtHint: "The accent follows the cover of what's playing. The background always does.",
    deviceCheck: 'Device check',
    deviceHint: 'What the Android side sees: permission, media rows, player service',
    lastCrash: 'Last crash',
    lastCrashHint: 'The stack trace from the last time the app closed on its own',
    clearLibrary: 'Clear library',
    clearLibraryHint: 'Forget the index. Your files are untouched.',
    nothingPlaying: 'Nothing playing',
    playingFrom: 'Playing from',
    recentlyPlayed: 'Recently played',
    madeForYou: 'Made for you',
    seeAll: 'See all',
    all: 'All',
    noAlbum: 'No album name',
    noCover: 'No cover',
    stats: (n, a, d) => `${n} tracks · ${a} albums · ${d}`,
    mixRepeat: 'On repeat', mixRepeatSub: 'Your most played',
    mixRecent: 'Recently added', mixRecentSub: 'The newest files here',
    mixShuffle: "Today's shuffle", mixShuffleSub: 'A new draw every day',
    mixForgotten: 'Not played in a while', mixForgottenSub: 'Over three weeks unheard',
    addedTracks: (n) => `Added ${n} tracks`,
    addedDevice: (n) => `Added ${n} tracks from this device`, libraryUpToDate: 'Library is already up to date',
    refreshed: (n) => `Refreshed ${n} tracks`,
    diagHelp: 'If a scan finds nothing, mediaRows tells us whether Android itself has indexed any audio. withCover says how many of your files carry a cover we could read.',
    fetchCovers: 'هات الأغلفة الناقصة', fetchCoversHint: 'بيدوّر على غلاف لكل أغنية من غير غلاف، وبيحطّه بس لو مفيش حاجة موجودة.',
    clearCovers: 'امسح الأغلفة اللي اتجابت', clearCoversHint: 'بيشيل بس الأغلفة اللي التطبيق جابها. أغلفتك متتمسحش.',
    tCoversStart: (n) => `بيدوّر على ${n} غلاف…`, tCoversDone: (f, m) => `اتجاب ${f} غلاف${m ? `، ${m} ملقاش` : ''}`,
    tCoversCleared: (n) => `اتمسح ${n} غلاف`, tNoMissingCovers: 'كل أغنية عندها غلاف بالفعل',
    hideCallsHint: 'مش بتظهر في المكتبة ولا في الميكسات. تقدر ترجّعها من هنا في أي وقت.',
    tScanning: 'بيفحص الجهاز…', tReadingFolder: 'بيقرا المجلد…', tNoAudioFolder: 'مفيش ملفات صوت في المجلد ده',
    tReadingFiles: 'بيقرا الملفات…', tSourceRemoved: 'المصدر اتشال', tLibraryCleared: 'المكتبة اتمسحت',
    tPlaylistCreated: 'القائمة اتعملت', tNothingImported: 'مفيش حاجة اتضافت. بص على فحص الجهاز في الإعدادات.',
    tCrashCleared: 'سجل الكراش اتمسح', tReconnected: 'المكتبة رجعت', tDemoMissing: 'المكتبة التجريبية مش متاحة',
    tPlayingNext: 'بيتشغل بعد كده', tRemovedFromLibrary: 'اتشالت من المكتبة', tAddedToPlaylist: 'اتضافت للقائمة',
    tAlbumQueued: 'الألبوم اتحط في القائمة', tCoverFailed: 'الغلاف ده مش عارف أحمّله',
    tNoAudioSelection: 'مفيش ملفات صوت في اللي اخترته', tNoAccess: 'مفيش صلاحية للموسيقى',
    tNoAudioPhone: 'مفيش ملفات صوت في مكتبة التليفون',
    fetchCovers: 'هات الأغلفة الناقصة', fetchCoversHint: 'بيدوّر على غلاف لكل أغنية من غير غلاف، وبيحطّه بس لو مفيش حاجة موجودة.',
    clearCovers: 'امسح الأغلفة اللي اتجابت', clearCoversHint: 'بيشيل بس الأغلفة اللي التطبيق جابها. أغلفتك متتمسحش.',
    tCoversStart: (n) => `بيدوّر على ${n} غلاف…`, tCoversDone: (f, m) => `اتجاب ${f} غلاف${m ? `، ${m} ملقاش` : ''}`,
    tCoversCleared: (n) => `اتمسح ${n} غلاف`, tNoMissingCovers: 'كل أغنية عندها غلاف بالفعل',
    hideCallsHint: 'مش بتظهر في المكتبة ولا في الميكسات. تقدر ترجّعها من هنا في أي وقت.',
    fetchCovers: 'Fetch missing covers', fetchCoversHint: 'Looks up a cover for every track that has none, and writes it only where nothing exists.',
    clearCovers: 'Remove fetched covers', clearCoversHint: 'Removes only the covers the app fetched. Yours are untouched.',
    tCoversStart: (n) => `Looking up ${n} covers…`, tCoversDone: (f, m) => `Fetched ${f} covers${m ? `, ${m} not found` : ''}`,
    tCoversCleared: (n) => `Removed ${n} covers`, tNoMissingCovers: 'Every track already has a cover',
    hideCallsHint: 'They stay out of the library and the mixes. Bring them back here any time.',
    tScanning: 'Scanning this device…', tReadingFolder: 'Reading folder…', tNoAudioFolder: 'No audio files in that folder',
    tReadingFiles: 'Reading files…', tSourceRemoved: 'Source removed', tLibraryCleared: 'Library cleared',
    tPlaylistCreated: 'Playlist created', tNothingImported: 'Nothing imported. Check the device check row in Settings.',
    tCrashCleared: 'Crash log cleared', tReconnected: 'Library reconnected', tDemoMissing: 'Demo library unavailable',
    tPlayingNext: 'Playing next', tRemovedFromLibrary: 'Removed from library', tAddedToPlaylist: 'Added to playlist',
    tAlbumQueued: 'Album queued', tCoverFailed: 'That cover could not be downloaded',
    tNoAudioSelection: 'No audio files in that selection', tNoAccess: 'Access to your music was not granted',
    tNoAudioPhone: "No audio files found in this phone's media library",
    sheetNowPlaying: 'Now playing', sheetAddPlaylist: 'Add to playlist', sheetSpeed: 'Playback speed',
    sheetSleep: 'Sleep timer', sheetSort: 'Sort songs', sheetEdit: 'Edit info',
    sheetEqualiser: 'Equaliser', sheetAddMusic: 'Add music', sheetQueue: 'Queue',
    emptyNothing: 'Nothing here', emptyNoMatches: 'No matches',
    emptyNoMatchesBody: (q) => `Nothing in your library matches “${q}”.`,
    emptyNothingQueued: 'Nothing queued.',
    emptyAlbum: 'Album not found', emptyArtist: 'Artist not found',
    emptyFolder: 'Folder not found', emptyPlaylist: 'Playlist not found',
    emptyRecent: 'Nothing played yet. Start something.',
    driveFetching: 'Fetching the file from Drive…',
    driveNotShared: 'That link is not shared publicly. In Drive: Share, then Anyone with the link, then try again.',
    addFromLink: 'Add from a link', addFromLinkHint: 'Paste a link to an audio file and it downloads into your library.',
    linkPlaceholder: 'https://…', linkAdd: 'Download', tLinkBad: 'That link is not an audio file', tLinkFail: (e) => `Download failed: ${e}`,
    tLinkDone: (n) => `Added ${n} from the link`,
    rootFolder: 'No folder',
    selectMode: 'Select tracks', selectHint: 'Pick the tracks you want to change',
    selectedCount: (n) => `${n} selected`, editSelected: 'Edit details', cancelSelect: 'Cancel',
    bulkArtist: 'Artist', bulkAlbum: 'Album', bulkApply: 'Apply to selected',
    bulkDone: (n) => `Updated ${n} tracks`,
    bulkCover: 'Cover', bulkCoverSearch: 'Search a cover', bulkCoverUse: 'Use this cover',
    bulkCoverDone: (n) => `Cover changed on ${n} tracks`, selectAll: 'Select all',

    archiveTitle: 'Free full files · Internet Archive', archiveHint: 'Public collections you are allowed to download as whole files.',
    archiveDownload: 'Download', archiveNone: 'No audio file in that item',
    catalogTitle: 'Search the catalog', catalogHint: 'One search across several sources. Every result says where it came from and whether it is a 30-second preview or a whole file you can download.',
    catalogPlaceholder: 'Song or artist', catalogSearch: 'Search', catalogEmpty: 'Type something and search.',
    catalogNoResults: 'No results for that', previewPlay: 'Play 30s', previewPlayFull: 'Play', previewStop: 'Stop', previewFailed: 'That track could not be played from its source.', catTranslitNote: 'Nothing under that spelling. These are from "{as}", the Latin spelling of what you typed.', catSpokenNote: 'Spoken word, from LibriVox - public domain audiobooks, not music.',
    previewOnly: 'Preview only · 30 seconds', catalogSource: 'Public catalog',
    catFullFile: 'Full file', catFromCatalog: 'From the catalog', catLooking: 'Looking…',
    ytSection: 'From YouTube', ytLooking: 'Looking on YouTube…', ytNone: 'YouTube found nothing', ytFailed: 'YouTube did not answer', ytGet: 'Download', ytWorking: 'Downloading…', ytSaved: 'Saved to your library', ytFailedFile: 'No site produced the file', ytNoNet: 'No connection',
    ytTrying: (i, n, site) => `Trying ${site} (${i}/${n})…`, ytFallbackOpened: 'The sites refused - opened in your browser; download it, then share it back here',
    ytRetry: 'Open again', ytSavedShort: 'Saved', ytInBrowser: 'Opened in your browser - download it, then share it back here', ytNoBrowser: 'No browser on this phone', ytRefused: 'The sites refused the request - not your phone, not your connection',
    catNoteMixed: '{full} of {total} results are whole files. The rest are 30-second previews.', catNoAnswer: 'The catalog did not answer. Your library results above are complete.',
    downloadedTo: 'Downloaded and saved to {where}.', pickPlaylistNow: 'Which playlist should it go in?', statHoursListened: 'listening time', spanHourShort: 'h', spanMinShort: 'm', smartNeedsRule: 'Pick at least one rule, otherwise the playlist would be empty.', ruleNoRules: 'no rules set',
    clearHistory: 'Clear listening history', clearHistoryHint: 'Play counts and listening time go back to zero. Your library and files are untouched.',
    clearHistoryAsk: 'This clears every play count and all measured listening time, and it cannot be undone. Reports for past months stay. Clear it?',
    clearHistoryDone: 'Cleared. {n} tracks are back to zero.', pastMonths: 'Past months',
    reportLine: '{plays} plays · {tracks} tracks · {span}', monthRolled: 'Last month was saved and counting started fresh.',
    recapTitle: 'Monthly recap', stKicker: 'Your month in Venx', stIntro: 'Everything here comes from time you actually played, not the length of your library.', stTimeKicker: 'Time listened', stTimeLine: 'Measured from real playback. Pausing and skipping are not listening.', stPlaysKicker: 'Plays', stPlaysLine: 'A play counts after you have really listened, not the moment a song opens.', stTrackKicker: 'Your track of the month', stArtistsKicker: 'Your artists', stPerDay: 'About {n} minutes a day.', stTap: 'Tap anywhere to continue', stAgain: 'Start again', recapOpen: 'See the recap for this month', recapKicker: 'Your month · {month}',
    recapSub: 'Time actually played, not the length of your library', recapPlays: 'plays', recapTracks: 'tracks',
    recapTopTracks: 'Top 3 tracks', recapTopArtists: 'Top 3 artists', recapHour: 'hours', recapMinute: 'minutes',
    recapFoot: 'From Venx · every number is a play that happened', recapThin: 'Thin month: this shows only what was measured.',
    recapLive: '{month} is still running, so these numbers keep moving.', recapCopy: 'Copy the numbers',
    recapCopied: 'Numbers copied.', recapMissing: 'No recap for that month', recapMissingHint: 'A recap is saved at the start of each month.', statsLibraryLine: 'Your library holds {tracks} tracks · {span} of music.', statsNotTimed: 'Listening time is timed from this build on. Earlier plays are kept, but their listening time was never measured, so there is no honest number for them.', catFrom: 'from', catFilterAll: 'All results', catFilterFull: 'Full downloads only', catNoFull: 'No full file for this search. Every result here is a 30-second preview.', catSourceDown: 'No answer from {sources}. The rest are shown.',
    themeInk: 'Ink', themeAmoled: 'AMOLED', themePorcelain: 'Porcelain', themeDune: 'Dune', themeTide: 'Tide', themeAuto: 'Auto',
    layoutLabel: 'Now playing layout', layoutCover: 'Cover', layoutConsole: 'Console',
    seekRing: 'Ring', seekArc: 'Arc', seekWave: 'Wave', seekSegments: 'Blocks', seekBar: 'Bar', seekTape: 'Tape',
  },
};

let current = 'ar';

export function lang() { return current; }
export const __STR = STR;
// A key that has no entry must never reach the screen as a key. It becomes
// readable words, which is wrong but harmless, and it is visible enough to fix.
function humaniseKey(key) {
  const words = String(key)
    .replace(/Hint$/, '')
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/[_-]+/g, ' ')
    .trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : '';
}

export function t(key) {
  const v = STR[current]?.[key] ?? STR.en[key];
  if (v !== undefined) return v;
  return humaniseKey(key);
}

export async function initLang() {
  const s = await getSettings();
  // A fresh install speaks Arabic: this is his app, and the rule is that it speaks to
  // him in his language. English is a switch, not a default - and defaulting to English
  // meant the very first screen after installing was in the wrong language.
  //
  // The catch: builds from 0.2.73 until 0.2.194 defaulted to English, so an install
  // that old carries lang:'en' whether or not anyone ever asked for it. A stored value
  // from a default that was wrong is not a choice, and there was no way to tell them
  // apart - so langChosen now records the choice, and a record without it is migrated
  // to the app's own default once. Anyone who really picked English has the flag.
  const supported = ['ar', 'en'];
  // One-time, for installs that were carried in English: the switch sat in a corner
  // and he read an English app for hours without knowing it existed. An English value
  // that predates this build is not a considered choice, so it is set to Arabic once,
  // and the generation marker makes sure it never happens twice. Tapping the switch
  // after this is a real choice and is left alone for good.
  const LANG_GEN = 2;
  if (Number(s.langGen || 0) < LANG_GEN) {
    try { await setSettings({ lang: 'ar', langChosen: false, langGen: LANG_GEN }); } catch { /* keep going */ }
    current = 'ar';
    document.documentElement.lang = 'ar';
    document.documentElement.dir = 'rtl';
    return current;
  }
  let next;
  if (s.langChosen === true && supported.includes(s.lang)) {
    next = s.lang;
  } else {
    // the default first; the system language only as a tiebreak if it is not available
    const sys = (typeof navigator !== 'undefined' && String(navigator.language || '')).toLowerCase();
    next = supported.includes('ar') ? 'ar' : (sys.startsWith('ar') ? 'ar' : 'en');
    if (s.lang !== next) { try { await setSettings({ lang: next }); } catch { /* keep going */ } }
  }
  current = next;
  document.documentElement.lang = current;
  document.documentElement.dir = current === 'ar' ? 'rtl' : 'ltr';
  // Written here so the one screen that renders before the language loads can read the
  // choice without opening a database.
  try { localStorage.setItem('venx.lang', current); } catch { /* storage full */ }
  return current;
}

export async function setLang(next) {
  current = next === 'en' ? 'en' : 'ar';
  // this is a choice, not a default: from here on the migration never touches it
  await setSettings({ lang: current, langChosen: true });
  document.documentElement.lang = current;
  document.documentElement.dir = current === 'ar' ? 'rtl' : 'ltr';
  // The static markup is re-read here, not only at boot: switching the language used to
  // leave the tabs and the bar's own labels in the language he just left.
  try { applyStatic(document); } catch { /* a missing node is not a language failure */ }
  try { const { bus } = await import('./ui.js'); bus.emit('lang', current); } catch { /* same */ }
}

// anything in the static markup can carry data-i18n="key"
export function applyStatic(root = document) {
  // an attribute that has to be spoken, not read: aria-labels were the one place a
  // hardcoded English word survived into an otherwise Arabic screen
  for (const el of root.querySelectorAll('[data-i18n-aria],[data-i18n-label]')) {
    const key = el.dataset.i18nAria || el.dataset.i18nLabel;
    const v = STR[current]?.[key] ?? STR.en[key];   // lang is the getter, not the table
    if (v) el.setAttribute('aria-label', v);
  }
  for (const el of root.querySelectorAll('[data-i18n]')) {
    const key = el.dataset.i18n;
    if (!key) continue;
    // Some elements carry a key for their empty state but hold live text once a track
    // is playing. Re-reading the static text on a language change used to replace the
    // song with "nothing playing".
    if (el.hasAttribute('data-i18n-live')) continue;
    // the markup writes some keys in capitals; the tables are camelCase
    const camel = key.charAt(0).toLowerCase() + key.slice(1);
    const text = t(key) || t(camel);
    if (text && text !== key && text !== camel) el.textContent = text;
  }
}

// ---- Device check ---------------------------------------------------------
// These lines were written inside the sheet, half of them in Arabic, so an
// English app showed a mixed screen. They belong to the same table as
// everything else, in both languages.
Object.assign(STR.en, {
  diagPlayback: 'Playback: {state}',
  diagServiceNotRunning: 'Playback: the player service is not running{error}',
  diagNotifShown: 'notification shown',
  diagNoNotification: 'NO notification',
  diagSoundLive: 'sound is live',
  diagNoSound: 'no sound',
  diagSelf: 'Self check: {count} recorded, last was {when} - {tail}',
  diagSelfTail: 'session {session}, notification {notification}, sound {sound}',
  diagSelfNone: 'Self check: nothing recorded yet on this install',
  diagAtLaunch: 'at launch',
  diagOnReturn: 'on return to the app',
  diagPosted: 'posted',
  diagMissing: 'MISSING',
  diagUnknown: 'unknown',
  diagLive: 'live',
  diagSilent: 'silent',
  diagLastFailure: 'Last playback failure: {where} - {message}{track}',
  diagNoFailure: 'Last playback failure: none recorded',
  diagNotifBlocked: 'Notifications are refused: the lock screen card will not appear until you allow them in the phone settings.',
  diagNotifAllowed: 'Notifications are allowed.',
  diagUpgradeFirst: 'Library after upgrade: first run recorded, nothing to compare yet',
  diagUpgradeKept: 'Library survived the upgrade: {tracks} tracks, {covers} covers, {timed} timed lyric sets',
  diagUpgradeLost: 'Library LOST data in the upgrade: {dropped}',
  diagPauseNone: 'Pause and resume: nothing recorded yet, play something and pause it',
  diagPause: 'Pause and resume: {pauses} pauses, {resumes} resumes, {bg} background switches',
  diagWorstDrift: ', worst position drift {drift}s',
  diagEqNone: 'Equaliser: not tried yet',
  diagEq: 'Equaliser: {applied} applied, {refused} refused by the phone',
  diagJoin: 'Joins between tracks: {joins} changes, {rebuffers} had to refill the buffer, {dropouts} audio dropouts',
  diagJoinClean: ' (no hole)',
  diagJoinNone: 'Joins between tracks: not counted yet, let two tracks play one after the other',
  diagFadeOn: 'Fade at the join: {sec}s, applied on the phone',
  diagFadeOff: 'Fade at the join: off',
  diagInterruptNone: 'Interruptions: no call or app has stopped the sound yet',
  diagInterruptSome: 'Interruptions: the sound was stopped {pauses} times (a call or another app), it came back by itself {resumes} times',
  diagSettings: 'Language: {lang} · Hidden recordings: {hidden} · Volume levelling: {norm}',
  diagArabic: 'Arabic',
  diagOff: 'off',
  diagOpen: 'on',
  diagHiddenList: 'Folders treated as recordings: {list}',
  diagHiddenCount: 'Recording folders hidden: {folders}, files: {files}',
  diagTailOk: 'Queue tail: {rows} rows on the phone',
  diagTailFailed: 'Queue tail: did not reach the phone',
  diagNoHidden: 'No hidden recording folders',
  diagCard: 'Card buttons: {next} · {prev}',
  diagWidget: 'Widget: {state}',
  diagNative: 'Failures: {state}',
  diagNativeNotes: 'Notes: {state}',
  diagToast: 'Last toast: {state}',
  diagMediaRows: 'Android indexes {android} audio files; the library holds {library}',
  queueAppliesNext: 'The phone did not take the change; it applies from the next track.',
  diagNextYes: 'next available', diagNextNo: 'next not available',
  diagPrevYes: 'previous available', diagPrevNo: 'previous not available',
  diagLatency: 'Track start time: {ms} ms',
  diagLatencyNone: 'Track start time: not measured yet',
});
Object.assign(STR.ar, {
  diagPlayback: 'التشغيل: {state}',
  diagServiceNotRunning: 'التشغيل: خدمة المشغل مش شغالة{error}',
  diagNotifShown: 'الإشعار ظاهر',
  diagNoNotification: 'مفيش إشعار',
  diagSoundLive: 'الصوت شغال',
  diagNoSound: 'مفيش صوت',
  diagSelf: 'الفحص الذاتي: {count} مرة، آخرها {when} - {tail}',
  diagSelfTail: 'الجلسة {session}، الإشعار {notification}، الصوت {sound}',
  diagSelfNone: 'الفحص الذاتي: مفيش حاجة متسجلة على التركيب ده',
  diagAtLaunch: 'وقت الفتح',
  diagOnReturn: 'وقت الرجوع للتطبيق',
  diagPosted: 'ظاهر',
  diagMissing: 'ناقص',
  diagUnknown: 'مش معروف',
  diagLive: 'شغال',
  diagSilent: 'ساكت',
  diagLastFailure: 'آخر فشل تشغيل: {where} - {message}{track}',
  diagNoFailure: 'آخر فشل تشغيل: مفيش',
  diagNotifBlocked: 'الإشعارات مرفوضة: الكارت على شاشة القفل مش هيظهر لحد ما تسمح بيها من إعدادات التليفون.',
  diagNotifAllowed: 'الإشعارات مسموحة.',
  diagUpgradeFirst: 'المكتبة بعد التحديث: أول تشغيل متسجل، مفيش حاجة نقارنها',
  diagUpgradeKept: 'المكتبة عدت التحديث: {tracks} أغنية، {covers} غلاف، {timed} كلمات متوقتة',
  diagUpgradeLost: 'المكتبة ضاعت منها حاجات في التحديث: {dropped}',
  diagPauseNone: 'الوقف والاستكمال: مفيش حاجة متسجلة، شغّل حاجة ووقفها',
  diagPause: 'الوقف والاستكمال: {pauses} وقفة، {resumes} استكمال، {bg} تنقل بين التطبيقات',
  diagWorstDrift: '، أسوأ فرق في المكان {drift} ثانية',
  diagEqNone: 'تسوية الصوت: لسه ما اتجربتش',
  diagEq: 'تسوية الصوت: {applied} اتطبقوا، {refused} رفضهم التليفون',
  diagJoin: 'الوصلات بين الأغاني: {joins} انتقال، {rebuffers} منهم احتاج يعمّر البافر، و{dropouts} انقطاع في الصوت',
  diagJoinClean: ' (من غير فراغ)',
  diagJoinNone: 'الوصلات بين الأغاني: لسه ما اتعدّتش، سيب أغنيتين يشتغلوا ورا بعض',
  diagFadeOn: 'التلاشي عند الوصلة: {sec} ثانية، بيتطبق على الموبايل',
  diagFadeOff: 'التلاشي عند الوصلة: مقفول',
  diagInterruptNone: 'المقاطعات: مفيش مكالمة أو تطبيق وقف الصوت لحد دلوقتي',
  diagInterruptSome: 'المقاطعات: الصوت وقف {pauses} مرة (مكالمة أو تطبيق تاني)، ورجع لوحده {resumes} مرة',
  diagSettings: 'اللغة: {lang} · التسجيلات المخفية: {hidden} · تسوية الصوت: {norm}',
  diagArabic: 'العربية',
  diagOff: 'مقفولة',
  diagOpen: 'مفتوحة',
  diagHiddenList: 'مجلدات اتعاملت كتسجيلات: {list}',
  diagHiddenCount: 'مجلدات تسجيلات مخفية: {folders}، ملفات: {files}',
  diagTailOk: 'ذيل الطابور: {rows} أغنية على التليفون',
  diagTailFailed: 'ذيل الطابور: موصلش للتليفون',
  diagNoHidden: 'مفيش مجلدات تسجيلات مخفية',
  diagCard: 'أزرار الكارت: {next} · {prev}',
  diagNextYes: 'التالي متاح', diagNextNo: 'التالي مش متاح',
  diagWidget: 'الويدجت: {state}',
  diagNative: 'أعطال: {state}',
  diagNativeNotes: 'ملاحظات: {state}',
  diagToast: 'آخر تنبيه: {state}',
  diagMediaRows: 'أندرويد فهرس {android} ملف صوتي، والمكتبة فيها {library}',
  queueAppliesNext: 'التليفون مجابش التغيير؛ هيتطبق من الأغنية الجاية.',
  diagPrevYes: 'السابق متاح', diagPrevNo: 'السابق مش متاح',
  diagLatency: 'زمن بدء الأغنية: {ms} مللي ثانية',
  diagLatencyNone: 'زمن بدء الأغنية: لسه ما اتقاسش',
});

export function tf(key, vars = {}) {
  return t(key).replace(/\{(\w+)\}/g, (m, k) => (vars[k] !== undefined && vars[k] !== null ? String(vars[k]) : ''));
}

Object.assign(STR.en, {
  playlistName: 'Playlist name',
  playlistRename: 'Rename playlist',
  playlistEmptyHint: 'Give it a name, then add tracks from the track menu or from a selection',
});
Object.assign(STR.ar, {
  playlistName: 'اسم القائمة',
  playlistRename: 'غيّر اسم القائمة',
  playlistEmptyHint: 'سمّيها، وبعدين ضيف أغاني من قائمة الأغنية أو من التحديد',
});

Object.assign(STR.en, {
  playlistDelete: 'Delete playlist',
  playlistDeleteAsk: 'Delete "{name}"? The tracks stay in your library, only the list goes.',
});
Object.assign(STR.ar, {
  playlistDelete: 'امسح القائمة',
  playlistDeleteAsk: 'تمسح "{name}"؟ الأغاني هتفضل في المكتبة، القائمة بس هي اللي تروح.',
});

Object.assign(STR.en, {
  playlistReorder: 'Order in the playlist',
  tPlaylistReordered: 'Playlist order saved',
  cancel: 'Cancel',
  save: 'Save',
  saving: 'Saving…',
});
Object.assign(STR.ar, {
  playlistReorder: 'ترتيب القائمة',
  tPlaylistReordered: 'ترتيب القائمة اتحفظ',
  cancel: 'إلغاء',
  save: 'حفظ',
  saving: 'بيتحفظ…',
});

Object.assign(STR.en, { delete: 'Delete' });
Object.assign(STR.ar, { delete: 'امسح' });

Object.assign(STR.en, {
  addToQueue: 'Queue',
  tAddedToQueue: 'Added {n} to the queue',
  tRemoveTracks: 'Remove from library',
  tRemoveTracksAsk: 'Remove {n} from the library? The files stay on the phone, only Venx forgets them.',
  tRemovedCount: 'Removed {n}',
});
Object.assign(STR.ar, {
  addToQueue: 'الطابور',
  tAddedToQueue: 'اتضاف {n} للطابور',
  tRemoveTracks: 'شيل من المكتبة',
  tRemoveTracksAsk: 'تشيل {n} من المكتبة؟ الملفات هتفضل على التليفون، Venx بس هينساها.',
  tRemovedCount: 'اتشال {n}',
});

Object.assign(STR.en, { undo: 'Undo', tRestoredCount: 'Put {n} back' });
Object.assign(STR.ar, { undo: 'رجّع', tRestoredCount: 'رجّع {n}' });

Object.assign(STR.en, {
  tPlaylistDeleted: 'Deleted "{name}"',
  tPlaylistRestored: '"{name}" is back',
});
Object.assign(STR.ar, {
  tPlaylistDeleted: 'اتمسحت "{name}"',
  tPlaylistRestored: '"{name}" رجعت',
});

Object.assign(STR.en, { playbackGroup: 'Playback', deviceGroup: 'This device' });
Object.assign(STR.ar, { playbackGroup: 'التشغيل', deviceGroup: 'التليفون' });

Object.assign(STR.en, { tAddedOneToQueue: 'Added to the queue' });
Object.assign(STR.ar, { tAddedOneToQueue: 'اتضافت للطابور' });

Object.assign(STR.en, { diagLibraryLoad: 'Library load: {ms} ms for {tracks} tracks' });
Object.assign(STR.ar, { diagLibraryLoad: 'تحميل المكتبة: {ms} مللي ثانية لـ {tracks} أغنية' });

Object.assign(STR.en, {
  crossfade: 'Fade between tracks',
  crossfadeHint: 'Ease the end of one track into the start of the next',
  crossfadeNote: 'The tracks still join without a hole; this fades the volume at the join, it does not overlap the two tracks.',
  seconds: 'seconds',
  off: 'Off',
  tCrossfadeOn: 'Fading over {sec}s at the join',
  tCrossfadeOff: 'Fade off',
  backupsTitle: 'Backups',
  backupsHint: 'A copy of the library kept on this phone, once a day',
  backupsNone: 'No copies yet. One is made the next time the app opens with a library.',
  backupsLast: 'Last copy: {when}',
  backupsCount: '{n} copies · {size}', backupsCountOne: '1 copy · {size}',
  backupsRow: '{tracks} tracks · {playlists} playlists · {size}',
  backupsNow: 'Make a copy now',
  backupsRestore: 'Restore this copy',
  backupsNote: 'A copy holds the library\'s own data: favourites, play counts, playlists, and the names you gave tracks. Your audio files are not copied; they stay where they are.',
  backupsMade: 'Copy made',
  backupsEmpty: 'There is nothing to copy yet',
  restoreChanges: '{updated} to update, {unchanged} already the same, {missing} not on this phone',
  restoreChecked: 'Restored and checked: {matched} tracks match the copy',
  restoreNoMatch: 'None of the {wanted} tracks in this copy are on this phone yet. Add the folder your music lives in, then restore again. Your settings and playlists are applied either way.',
  restoreAppliedNoTracks: 'Settings and playlists restored. Tracks will match once your music folder is added.',
  backupPortable: 'Saved. The file holds your track info, playlists and settings, not your audio or covers.',
  restorePartial: 'Restored, but {bad} did not come back the way the copy has them ({matched} did)',
  efWriteTitle: 'Write into the file',
  efWriteOk: 'This file is {format}: title, artist and album are written into the file itself, so the change survives a rescan and shows up in other players.',
  efWriteOkCover: 'This file is {format}: title, artist, album and the cover are written into the file itself, so the change survives a rescan and shows up in other players.',
  efWriteNo: 'Venx can read {format} tags but cannot rewrite them yet. The change will stay inside the app and be lost the next time the file is rescanned.',
  efWriteWav: 'This file is {format}: title, artist and album are written into the file. WAV has no standard place for a cover, so a new cover stays inside Venx.',
  efWriteToggle: 'Write the change into the file too',
  efSavedFile: 'Saved and written into the file',
  efSavedAppOnly: 'Saved in Venx only',
  efSavedPartial: 'Saved {n} of {total} files',
  efWriteFailed: 'Saved in Venx, but the file refused the change: {reason}',
  efWriteUnverified: 'Written, but the file reads back as "{got}"',
  efNoFile: 'This track has no file to write to any more',
  efNoPermission: 'The folder did not allow the change',
  efTooLarge: 'This file is too large to rewrite from the app',
  efReadOnly: 'That format is read-only in Venx',
  dupTitle: 'Duplicates',
  dupRowHint: 'Find the same recording more than once',
  dupNone: 'No duplicates found in {count} tracks.',
  dupFound: '{groups} groups, {copies} extra copies, {size} could be freed',
  dupSameFile: 'Identical copies',
  dupSameName: 'Same title and artist',
  dupKeep: 'Keep this one',
  dupKeeping: 'Keeping this one',
  dupNote: 'Nothing is deleted here. Mark the copy you want to keep, and remove the others yourself when you are ready.',
});
Object.assign(STR.ar, {
  crossfade: 'تلاشي بين الأغاني',
  crossfadeHint: 'آخر الأغنية يخف وأول اللي بعدها يعلى',
  crossfadeNote: 'الأغاني لسه بتوصل ورا بعضها من غير فراغ؛ ده بيعمل تلاشي في الصوت عند الوصلة بس، مش تراكب بين الأغنيتين.',
  seconds: 'ثانية',
  off: 'مقفول',
  tCrossfadeOn: 'تلاشي {sec} ثانية عند الوصلة',
  tCrossfadeOff: 'التلاشي مقفول',
  backupsTitle: 'النسخ الاحتياطية',
  backupsHint: 'نسخة من المكتبة محفوظة على التليفون، مرة كل يوم',
  backupsNone: 'مفيش نسخ لسه. أول نسخة بتتعمل أول ما التطبيق يتفتح والمكتبة فيها حاجة.',
  backupsLast: 'آخر نسخة: {when}',
  backupsCount: '{n} نسخة · {size}', backupsCountOne: 'نسخة واحدة · {size}',
  backupsRow: '{tracks} أغنية · {playlists} قائمة · {size}',
  backupsNow: 'اعمل نسخة دلوقتي',
  backupsRestore: 'رجّع النسخة دي',
  backupsNote: 'النسخة فيها بيانات مكتبتك: المفضلة وعدد مرات التشغيل والقوايم والأسماء اللي انت كتبتها. ملفات الصوت نفسها مش بتتنسخ، بتفضل مكانها.',
  backupsMade: 'اتعملت نسخة',
  backupsEmpty: 'مفيش حاجة تتعمل نسخة منها لسه',
  restoreChanges: '{updated} هيتحدث، {unchanged} زي ما هو، {missing} مش موجود على التليفون ده',
  restoreChecked: 'اترجعت واتأكدت: {matched} أغنية مطابقة للنسخة',
  restoreNoMatch: 'مفيش ولا أغنية من الـ{wanted} اللي في النسخة دي على التليفون لسه. ضيف الفولدر اللي فيه موسيقاك وبعدين ارجع استورد تاني. الإعدادات والقوايم بتتطبق على أي حال.',
  restoreAppliedNoTracks: 'الإعدادات والقوايم اترجعت. الأغاني هتتطابق أول ما تضيف فولدر الموسيقى.',
  backupPortable: 'اتحفظ. الملف فيه بيانات أغانيك والقوايم والإعدادات، مش الصوت ولا الأغلفة.',
  restorePartial: 'اترجعت، بس {bad} مرجعوش زي ما هما في النسخة ({matched} رجعوا صح)',
  efWriteTitle: 'الكتابة جوه الملف',
  efWriteOk: 'الملف ده {format}: العنوان والفنان والألبوم بيتكتبوا جوه الملف نفسه، فالتغيير بيفضل بعد أي إعادة قراءة وبيبان في أي مشغل تاني.',
  efWriteOkCover: 'الملف ده {format}: العنوان والفنان والألبوم والغلاف بيتكتبوا جوه الملف نفسه، فالتغيير بيفضل بعد أي إعادة قراءة وبيبان في أي مشغل تاني.',
  efWriteNo: 'فينكس بيقرا تاجات {format} بس لسه مش بيعرف يكتبها. التغيير هيفضل جوه التطبيق وهيتلغي أول ما الملف يتقرا تاني.',
  efWriteWav: 'الملف ده {format}: العنوان والفنان والألبوم بيتكتبوا جوه الملف. الـ WAV ملهوش مكان معروف للغلاف، فالغلاف الجديد هيفضل جوه فينكس.',
  efWriteToggle: 'اكتب التغيير جوه الملف كمان',
  efSavedFile: 'اتحفظ واتكتب جوه الملف',
  efSavedAppOnly: 'اتحفظ في فينكس بس',
  efSavedPartial: 'اتحفظ {n} من {total} ملف',
  efWriteFailed: 'اتحفظ في فينكس، بس الملف رفض التغيير: {reason}',
  efWriteUnverified: 'اتكتب، بس الملف بيرجع بيقول "{got}"',
  efNoFile: 'الأغنية دي ملهاش ملف يتكتب فيه خلاص',
  efNoPermission: 'الفولدر مش سامح بالتغيير',
  efTooLarge: 'الملف ده كبير أوي على إن التطبيق يكتبه',
  efReadOnly: 'الصيغة دي للقراءة بس في فينكس',
  dupTitle: 'المكرر',
  dupRowHint: 'لاقي نفس الأغنية أكتر من مرة',
  dupNone: 'مفيش مكرر في {count} أغنية.',
  dupFound: '{groups} مجموعة، {copies} نسخة زيادة، ممكن يتوفر {size}',
  dupSameFile: 'نسخ متطابقة',
  dupSameName: 'نفس الاسم والفنان',
  dupKeep: 'سيب دي',
  dupKeeping: 'هنسيب دي',
  dupNote: 'مفيش حذف هنا. علّم النسخة اللي عايز تسيبها، وشيل الباقي بنفسك لما تكون جاهز.',
});

Object.assign(STR.en, {
  listening: 'Listening',
  listeningOpen: 'Open',
  statPlays: 'plays',
  statTracksPlayed: 'tracks played',
  statHours: 'hours of music',
  mostPlayed: 'Most played',
  topArtists: 'Top artists',
  statsEmpty: 'Nothing played yet',
  statsEmptyHint: 'Play a few songs and this screen fills itself in.',
});
Object.assign(STR.ar, {
  listening: 'سماعك',
  listeningOpen: 'افتح',
  statPlays: 'مرة تشغيل',
  statTracksPlayed: 'أغنية اتشغلت',
  statHours: 'ساعة موسيقى',
  mostPlayed: 'الأكثر تشغيل',
  topArtists: 'أكتر فنانين',
  statsEmpty: 'لسه مفيش حاجة اتشغلت',
  statsEmptyHint: 'شغّل كام أغنية والشاشة دي هتتعبى لوحدها.',
});

Object.assign(STR.en, {
  statMinutes: 'minutes of music',
  newSmart: 'Smart playlist',
  ruleGenre: 'Genre',
  ruleArtist: 'Artist',
  ruleAlbum: 'Album',
  ruleAnyAlbum: 'Any album',
  rulePlayedWithin: 'Played in the last',
  ruleOrder: 'Order',
  preset_recent: 'Recently played',
  preset_most: 'Most played',
  preset_rest: 'Not played in a while',
  preset_added: 'Recently added',
  sortLibrary: 'Library order',
  sortByPlays: 'most plays first',
  sortByRecent: 'last played first',
  sortByAdded: 'newest first',
  sortByTitle: 'A to Z',
  statsTopAlbums: 'Most played albums',
  statsByMonth: 'By month',
  statsMonthRow: '{plays} plays · {span}',
  statsMonthGap: 'Monthly history starts with this version. Before it, the app kept a total per track and the last time it was played, so the months before today cannot be rebuilt and are not drawn.',
  statsMonthEmpty: 'Nothing counted this month yet.',
  ruleNotPlayed: 'Not played in',
  smartEdit: 'Edit the rules',
  smartUpdated: 'Rules updated',
  smartFillsItself: 'Fills itself from the rules below',
  playNothingHere: 'There is nothing here to play yet.',
  playFailed: 'Could not start playing.',
  playWord: 'Play',
  actionFailed: '{what} did not work.',
  somethingFailed: 'Something did not work.',
  nothingToAdd: 'There is nothing here to add yet.',
  trackGone: 'That track is not in the library any more.',
  folderGone: 'That folder is not in the library any more.',
  shareFailed: 'That shared file could not be read.',
  ariaSeek: 'Seek',
  upgradeLost: (n) => `Update lost ${n} track(s) from the library`,
  sharedOne: (n) => `Added: ${n}`, sharedMany: (n) => `Added ${n} files`,
  copyFailed: 'Could not copy that.',
  details: 'Details',
  failureDetails: 'What went wrong',
  copyDetails: 'Copy the details',
  copyDetailsDone: 'Details copied',
  ruleAnyArtist: 'Any artist',
  ruleGenreAny: 'any',
  ruleYearFrom: 'Year from',
  ruleYearTo: 'Year to',
  rulePlays: 'Played at least',
  ruleAdded: 'Added in the last',
  ruleFav: 'Favourites only',
  ruleEverything: 'everything',
  smartName: 'Smart · {genre}',
  tSmartCreated: 'Smart playlist created',
  days: 'days',
});
Object.assign(STR.ar, {
  statMinutes: 'دقيقة موسيقى',
  newSmart: 'قائمة ذكية',
  ruleGenre: 'النوع',
  ruleArtist: 'الفنان',
  ruleAlbum: 'الألبوم',
  ruleAnyAlbum: 'أي ألبوم',
  rulePlayedWithin: 'اتشغلت في آخر',
  ruleOrder: 'الترتيب',
  preset_recent: 'اتشغلت قريب',
  preset_most: 'الأكتر تشغيل',
  preset_rest: 'مش متشغلة من فترة',
  preset_added: 'اتضافت قريب',
  sortLibrary: 'ترتيب المكتبة',
  sortByPlays: 'الأكتر تشغيل الأول',
  sortByRecent: 'آخر تشغيل الأول',
  sortByAdded: 'الأحدث الأول',
  sortByTitle: 'أبجديًا',
  statsTopAlbums: 'الألبومات الأكتر تشغيل',
  statsByMonth: 'بالشهر',
  statsMonthRow: '{plays} تشغيل · {span}',
  statsMonthGap: 'سجل الشهور بيبدأ من الإصدار ده. قبله التطبيق كان بيحفظ مجموع لكل أغنية وآخر مرة اتشغلت، فالشهور اللي فاتت مش ممكن تتبني تاني ومش مرسومة.',
  statsMonthEmpty: 'مفيش حاجة اتعدت الشهر ده لسه.',
  ruleNotPlayed: 'مش متشغلة من',
  smartEdit: 'عدّل القواعد',
  smartUpdated: 'القواعد اتعدلت',
  smartFillsItself: 'بيتملا لوحده من القواعد اللي تحت',
  playNothingHere: 'مفيش حاجة هنا تتشغل لسه.',
  playFailed: 'مش قادر يبدأ التشغيل.',
  playWord: 'التشغيل',
  actionFailed: '{what} مشتغلتش.',
  somethingFailed: 'فيه حاجة مشتغلتش.',
  nothingToAdd: 'مفيش حاجة هنا تتضاف لسه.',
  trackGone: 'الأغنية دي مش في المكتبة خلاص.',
  folderGone: 'الفولدر ده مش في المكتبة خلاص.',
  shareFailed: 'الملف اللي اتشارك مش مقروء.',
  ariaSeek: 'اسحب لتقديم أو تأخير الأغنية',
  upgradeLost: (n) => `التحديث ضيّع ${n} أغنية من المكتبة`,
  sharedOne: (n) => `اتضافت: ${n}`, sharedMany: (n) => `اتضاف ${n} ملفات`,
  copyFailed: 'مش قادر ينسخ ده.',
  details: 'التفاصيل',
  failureDetails: 'إيه اللي حصل',
  copyDetails: 'انسخ التفاصيل',
  copyDetailsDone: 'التفاصيل اتنسخت',
  ruleAnyArtist: 'أي فنان',
  ruleGenreAny: 'أي حاجة',
  ruleYearFrom: 'السنة من',
  ruleYearTo: 'السنة لـ',
  rulePlays: 'اتشغلت على الأقل',
  ruleAdded: 'اتضافت في آخر',
  ruleFav: 'المفضلة بس',
  ruleEverything: 'كل حاجة',
  smartName: 'ذكية · {genre}',
  tSmartCreated: 'القائمة الذكية اتعملت',
  days: 'يوم',
});

Object.assign(STR.en, {
  lookupInfo: 'Look up missing info',
  onlineLookups: 'Online lookups',
  onlineLookupsHint: 'Covers, lyrics and translation ask the internet. Turned off, nothing leaves the phone, and only the covers and lyrics already saved will show.',
  lookupsOff: 'Online lookups off - nothing leaves the phone',
  lookupsOn: 'Online lookups on',
  lookupHint: 'Title, artist, album and year for tracks that are missing them',
  lookupCount: '{n} tracks have a missing title, artist, album or year',
  lookupSafety: 'Only blank fields are written. Anything you typed is left alone, and one Undo puts every value back.',
  lookupGo: 'Look up the first {n}',
  lookupProgress: 'Looking up {i} of {n}',
  lookupNothing: 'Nothing found for these. Try again later or edit one by hand.',
  autoFillDone: 'Filled in the missing details for {n} tracks.',
  autoFillOne: 'Filled in the missing details for one track.',
  updateCheck: 'App updates',
  updateCurrent: 'You have Venx {version}.',
  updateChecking: 'Checking for a newer build…',
  updateNone: 'Could not reach the update page. Nothing was changed.',
  updateUpToDate: 'No newer build. The newest one is {version}.',
  updateCheckAgain: 'Check again',
  updateReady: 'A newer Venx is ready',
  updateReadyBody: 'Venx {version} is out. You have {current}. It downloads here and your phone asks before anything is installed.',
  updateInstall: 'Download and install',
  updateDownloading: 'Downloading…',
  updateHandedOver: 'Downloaded and checked. Your phone is asking whether to install it.',
  notNow: 'Not now',
  normalise: 'Same loudness for every track',
  normaliseHint: 'Each track is measured once and turned to the same level, so a quiet album is not lost next to a loud one.',
  normaliseOn: 'Tracks will be levelled as they play',
  normaliseOff: 'Tracks play at their own level',
  castRow: 'Play on a TV',
  castUnsupported: 'Casting is not available on this phone, because it has no Google Play Services.',
  castNoDevice: 'No device on this network can play this. Make sure the TV is on the same Wi-Fi as the phone.',
  castConnecting: 'Connecting to the device…',
  castSent: 'Playing on the TV',
  castFailed: 'The TV did not start playing it.',
  castNoFile: 'This track cannot be sent to the TV.',
  castStop: 'Stop casting',

  autoFilledNote: 'The title and names here were filled in automatically from the iTunes catalogue. Only empty fields were written.',
  undoFill: 'Undo the filled details',
  lookupOff: 'Online lookups are off, so nothing can be looked up. Turn them on in Settings first.',
  lookupNone: 'Every track already has its title, artist, album and year',
  lookupDone: 'Filled in {n} tracks',
});
Object.assign(STR.ar, {
  lookupInfo: 'دوّر على الناقص',
  onlineLookups: 'بحث أونلاين',
  onlineLookupsHint: 'الأغلفة والكلمات والترجمة بتطلب من النت. لو قفلتها، مفيش حاجة بتطلع من التليفون، وهتشوف بس الأغلفة والكلمات المحفوظة عندك.',
  lookupsOff: 'البحث الأونلاين مقفول - مفيش حاجة بتطلع من التليفون',
  lookupsOn: 'البحث الأونلاين شغّال',
  lookupHint: 'الاسم والفنان والألبوم والسنة للأغاني اللي ناقصاها',
  lookupCount: '{n} أغنية ناقصها اسم أو فنان أو ألبوم أو سنة',
  lookupSafety: 'بيكتب في الخانات الفاضية بس. اللي كتبته بإيدك مش هيتغير، وزرار رجّع واحد بيرجع كل حاجة.',
  lookupGo: 'دوّر على أول {n}',
  lookupProgress: 'بيدوّر على {i} من {n}',
  lookupNothing: 'مفيش نتيجة ليهم. جرب تاني بعدين أو ظبطها بإيدك.',
  autoFillDone: 'امتلا الناقص لـ {n} أغنية.',
  autoFillOne: 'امتلا الناقص لأغنية واحدة.',
  updateCheck: 'تحديثات التطبيق',
  updateCurrent: 'عندك Venx {version}.',
  updateChecking: 'بيدوّر على نسخة أحدث…',
  updateNone: 'مش موصل لصفحة التحديث. مفيش حاجة اتغيرت.',
  updateUpToDate: 'مفيش نسخة أحدث. الأحدث هي {version}.',
  updateCheckAgain: 'دوّر تاني',
  updateReady: 'فيه نسخة أحدث من Venx',
  updateReadyBody: 'نسخة Venx {version} نزلت. عندك {current}. بتتنزّل هنا والتليفون بيسألك قبل ما يثبّت أي حاجة.',
  updateInstall: 'نزّل وثبّت',
  updateDownloading: 'بينزّل…',
  updateHandedOver: 'نزلت واتأكدت. التليفون بيسألك تثبّتها ولا لأ.',
  notNow: 'مش دلوقتي',
  normalise: 'نفس الصوت لكل الأغاني',
  normaliseHint: 'كل أغنية بتتقاس مرة، وبتتظبط على نفس المستوى، فالألبوم الهادي مش بيضيع جانب اللي صوته عالي.',
  normaliseOn: 'الأغاني هتتساوى وهي شغالة',
  normaliseOff: 'كل أغنية بتشتغل بمستواها',
  castRow: 'شغّلها على التليفزيون',
  castUnsupported: 'البث للتليفزيون مش متاح على التليفون ده، لأنه مفيهوش خدمات جوجل بلاي.',
  castNoDevice: 'مفيش جهاز على الشبكة دي يقدر يشغّلها. اتأكد إن التليفزيون على نفس الواي فاي بتاع التليفون.',
  castConnecting: 'بيتصل بالجهاز…',
  castSent: 'بتشتغل على التليفزيون',
  castFailed: 'التليفزيون مبداش يشغّلها.',
  castNoFile: 'الأغنية دي مش ممكن تتبعت للتليفزيون.',
  castStop: 'اقفل البث',

  autoFilledNote: 'الاسم والتفاصيل دي اتملت أوتوماتيك من كتالوج iTunes. اللي اتكتب هو الخانات الفاضية بس.',
  undoFill: 'رجّع التفاصيل اللي اتملت',
  lookupOff: 'البحث أونلاين مقفول، فمفيش حاجة تتدوّر. شغّله من الإعدادات الأول.',
  lookupNone: 'كل الأغاني عندها اسم وفنان وألبوم وسنة',
  lookupDone: 'اتظبطت {n} أغنية',
});

Object.assign(STR.en, { lookupCountOne: '1 track is missing its title, artist, album or year' });
Object.assign(STR.ar, { lookupCountOne: 'أغنية واحدة ناقصها اسم أو فنان أو ألبوم أو سنة' });

Object.assign(STR.en, {
  lyrTranslation: 'Translate to Arabic',
  lyrTranslating: 'Translating…',
  lyrTranslationNotice: 'Send these lyrics to Google Translate for an Arabic translation? No audio is sent.',
  lyrTranslationFailed: 'Could not translate the lyrics. Try again later.',
  lyrTranslationClose: 'Close',
});
Object.assign(STR.ar, {
  lyrTranslation: 'ترجم للعربي',
  lyrTranslating: 'بيترجم…',
  lyrTranslationNotice: 'تبعت الكلمات دي لترجمة Google عشان تترجمها للعربي؟ الصوت مش هيتبعت.',
  lyrTranslationFailed: 'الترجمة ما اشتغلتش. جرب تاني بعدين.',
  lyrTranslationClose: 'اقفل',
});

Object.assign(STR.en, {
  ringtoneSet: 'Set as ringtone',
  ringtoneAbout: 'Venx saves a copy in Ringtones and sets it as your default call ringtone. Your original file stays unchanged.',
  ringtoneSettings: 'Open Android settings',
  ringtonePermission: 'Allow Venx to modify system settings, then return and tap Set as ringtone again.',
  ringtoneReturn: 'After allowing Venx to modify system settings, return here and tap Set as ringtone.',
  ringtoneSettingsError: 'Could not open Android settings. Look for Modify system settings in your phone settings.',
  ringtoneUnsupported: 'Setting a ringtone from Venx requires Android 10 or newer.',
  ringtoneSource: 'Venx could not read this file from the device library.',
  ringtoneFormat: 'This audio format cannot be set as a ringtone in Venx.',
  ringtoneSize: 'Choose a track under 100 MB.',
  ringtoneSaving: 'Saving ringtone…',
  ringtoneUnconfirmed: 'Venx could not confirm the change. Check the ringtone in Android sound settings.',
  ringtoneFailed: 'Could not set the ringtone.',
  ringtoneDone: 'Default ringtone set',
});
Object.assign(STR.ar, {
  ringtoneSet: 'خلّيها نغمة رنين',
  ringtoneAbout: 'Venx هيحفظ نسخة في مجلد النغمات ويخلّيها نغمة المكالمات الافتراضية. الملف الأصلي مش هيتغيّر.',
  ringtoneSettings: 'افتح إعدادات أندرويد',
  ringtonePermission: 'اسمح لـ Venx بتعديل إعدادات النظام، وارجع دوس على زر النغمة تاني.',
  ringtoneReturn: 'بعد ما تسمح لـ Venx بتعديل إعدادات النظام، ارجع واضغط زر النغمة.',
  ringtoneSettingsError: 'ما قدرناش نفتح الإعدادات. دوّر على تعديل إعدادات النظام في إعدادات التليفون.',
  ringtoneUnsupported: 'تعيين النغمة من Venx محتاج أندرويد ١٠ أو أحدث.',
  ringtoneSource: 'Venx ما قدرش يقرا الملف من مكتبة التليفون.',
  ringtoneFormat: 'Venx ما يقدرش يعيّن صيغة الصوت دي كنغمة.',
  ringtoneSize: 'اختار أغنية أصغر من ١٠٠ ميجابايت.',
  ringtoneSaving: 'جاري حفظ النغمة…',
  ringtoneUnconfirmed: 'Venx ما قدرش يتأكد من تغيير النغمة. بص على النغمة من إعدادات الصوت.',
  ringtoneFailed: 'ما قدرناش نغيّر نغمة الرنين.',
  ringtoneDone: 'النغمة الافتراضية اتغيّرت',
});

Object.assign(STR.en, {
  wifiSafeHint: 'Use the full address or QR on trusted Wi-Fi. The link works for ten minutes and is not encrypted. Up to 32 MB per file, 128 MB per session. Files are saved in Music/Venx.',
  wifiExpired: 'The transfer link expired. Start again for a new link.',
  wifiNeedsNetwork: 'Connect the phone to Wi-Fi first.',
  wifiNeedsVersion: 'Wi-Fi transfer requires Android 10 or newer.',
  wifiStartFailed: 'Could not start transfer.',
  wifiScanFailed: 'File saved in Music/Venx. Refresh the library to see it.',
});
Object.assign(STR.ar, {
  wifiSafeHint: 'استخدم العنوان كامل أو الـQR على واي فاي موثوق. الرابط شغال عشر دقايق والاتصال مش مشفّر. الحد ٣٢ ميجا للملف و١٢٨ ميجا للجلسة. الملفات بتتحفظ في Music/Venx.',
  wifiExpired: 'رابط النقل انتهى. ابدأ تاني عشان تاخد رابط جديد.',
  wifiNeedsNetwork: 'وصّل التليفون بالواي فاي الأول.',
  wifiNeedsVersion: 'النقل بالواي فاي محتاج أندرويد ١٠ أو أحدث.',
  wifiStartFailed: 'ما قدرناش نبدأ النقل.',
  wifiScanFailed: 'الملف اتحفظ في Music/Venx. حدّث المكتبة عشان تشوفه.',
});

Object.assign(STR.en, {
  backupHint:'Saves track details, favourites, play counts, playlists, and some settings. Does not include audio, artwork, or lyrics.',
  restorePreview:'Tracks to update: {tracks}. Playlists to add: {playlists}. Missing or ambiguous tracks skipped: {missing}. Some settings may change. No audio files will change.',
  restoreSummary:'Restored tracks: {tracks}. Playlists added: {playlists}.',
  restoreTooLarge:'This backup is over 8 MB and cannot be opened.',
  restoreFailed:'Could not restore this backup.',
});
Object.assign(STR.ar, {
  backupHint:'بيحفظ بيانات الأغاني والمفضلة وعدد مرات التشغيل والقوائم وبعض الإعدادات. مش بيحفظ الصوت أو الأغلفة أو الكلمات.',
  restorePreview:'أغاني هتتحدّث: {tracks}. قوائم هتتضاف: {playlists}. أغاني ناقصة أو مش مؤكدة هتتخطى: {missing}. ممكن بعض الإعدادات تتغيّر، بس ملفات الصوت مش هتتغيّر.',
  restoreSummary:'اترجعت بيانات {tracks} أغنية واتضافت {playlists} قائمة.',
  restoreTooLarge:'ملف النسخة أكبر من ٨ ميجا ومش هيتفتح.',
  restoreFailed:'ما قدرناش نرجّع النسخة دي.',
});

// A block of English wording had been pasted into the Arabic table, where it
// overwrote the Arabic lines above it, so Arabic screens showed English. The
// Arabic wording already written for those keys wins here; nothing is invented.
Object.assign(STR.ar, {
  wifiImported: (n) => `اتضافت ${n} أغنية من الكمبيوتر`,
  wifiCode: 'الكود',
  wifiTitle: 'نقل من الكمبيوتر',
  wifiHint: 'افتح العنوان ده على الكمبيوتر، وبعدها اكتب الكود اللي تحت. الملفات بتدخل مكتبتك على طول.',
  wifiStart: 'ابدأ',
  wifiStop: 'أوقف',
  wifiRunning: 'شغال',
  wifiStopped: 'متوقف',
  wifiNote: 'المتصفح بيقفل لما تسيب الشاشة دي، ومفيش حاجة بتطلع من شبكتك.',
  wifiReceived: (n) => `اتنقل ${n} ملف`,
  wifiUnavailable: 'النقل بالواي فاي على التليفون بس',
  autoPlay: 'شغّل لما أوصّل',
  autoPlayHint: 'اختيارك لكل نوع: سماعات، بلوتوث. مقفول افتراضيًا.',
  autoPlayWired: 'سماعات سلكية',
  autoPlayBluetooth: 'بلوتوث',
  autoPlayOff: 'مقفول',
  autoPlayBtWhy: 'هيطلب إذن البلوتوث، وبعدها التشغيل يشتغل والتطبيق مقفول كمان.',
  autoPlayBtLimited: 'من غير الإذن، التشغيل بالبلوتوث بيشتغل بس والتطبيق مفتوح.',
  shareStory: 'شير كصورة',
  shareStoryDone: 'الصورة جاهزة',
  shareStoryFail: 'مقدرتش أعمل الصورة',
  fallbackPlaying: 'بيشتغل من المشغل الاحتياطي',
  sleepEnded: 'مؤقت النوم خلص. الموسيقى وقفت.',
  lyrKeptOld: 'مفيش نتايج للاسم ده، سبت الكلمات اللي كانت',
  lyrStillNone: 'لسه مفيش نتايج للاسم ده',
  lyrAllTimed: 'كل سطر ليه وقت بالفعل',
  lyrNoTimes: 'لسه مفيش أوقات متحددة',
  lyrTimingSaved: 'التوقيت اتحفظ للأغنية دي',
  loadLrc: 'افتح ملف .lrc',
  lrcLoaded: 'الكلمات اتقرت من الملف',
  lrcBad: 'الملف ده مش .lrc مقروء',
  mergeArtist: 'دمج الفنان ده مع فنان تاني',
  mergeArtistHint: 'اختار الفنان اللي عايز تحوّل الأغاني له.',
  mergeInto: 'ادمج هنا',
  mergedCount: (n) => `اتغيّر ${n} أغنية`,
  duplicates: 'الأغاني المكررة',
  duplicatesHint: 'نفس الأغنية موجودة أكتر من مرة.',
  dupNone: 'مفيش أغاني مكررة',
  dupCount: (n) => `${n} نسخة`,
  dupKeep: 'سيب واحدة وامسح الباقي',
  dupDone: (n) => `اتمسح ${n} نسخة زيادة`,
  dupOpen: 'بص على المكرر',
  backup: 'نسخة احتياطية',
  restore: 'استرجع من نسخة',
  restoreHint: 'بيقرا ملف النسخة ويطبّق اللي فيه على مكتبتك.',
  restoreConfirm: (n, m) => `هيتعدّل ${n} أغنية${m ? `، و${m} مش موجودة` : ''}. تحب نكمّل؟`,
  restoreDone: (n) => `اتطبّق على ${n} أغنية`,
  restoreBad: 'الملف ده مش نسخة فينكس',
  backupDone: 'النسخة اتنزّلت',
  normalise: 'سوّي مستوى الصوت',
  normaliseHint: 'الأغاني الهادية تتعلّى والعالية تتوطّى، على حسب قياس كل ملف.',
  analyseAudio: 'قياس صوت المكتبة',
  analyseHint: 'بيقيس كل أغنية مرة واحدة وبيحفظ النتيجة، بعد كده التسوية تشتغل.',
  analyseStart: (n) => `بيقيس ${n} أغنية…`,
  analyseDone: (d, f) => `اتقاس ${d} أغنية${f ? `، ${f} فشل` : ''}`,
  analyseNone: 'كل الأغاني اتقاست بالفعل',
  analyseProgress: (d, t, pct) => `اتقاس ${d} من ${t} (${pct}%)`,
  analysePaused: 'متوقف مؤقتًا',
  analyseResume: 'كمّل',
  analysePause: 'وقف مؤقتًا',
  analyseBattery: 'اتوقف عشان البطارية ضعيفة. اشحنه وكمّل.',
  analyseFinished: (d, f) => (f ? `اتقدر ${d} وفشل ${f}` : `اتقاس ${d} من ${d}`),
  analyseUnavailable: 'القياس بيشتغل على التليفون بس',
  refreshLib: 'حدّث المكتبة',
  refreshLibHint: 'بيدوّر على الملفات الجديدة في المجلدات اللي سمحت بيها ويضيفها. مش بيمسح حاجة.',
  refreshAdded: (n) => (n ? `اتضافت ${n} أغنية جديدة` : 'مفيش حاجة جديدة'),
  refreshMissing: (n) => `${n} ملف مش موجودين دلوقتي (مفيش حاجة اتشالت)`.replace('${n}', n),
  fetchCovers: 'هات الأغلفة الناقصة',
  fetchCoversHint: 'بيدوّر على غلاف لكل أغنية من غير غلاف، وبيحطّه بس لو مفيش حاجة موجودة.',
  clearCovers: 'امسح الأغلفة اللي اتجابت',
  clearCoversHint: 'بيشيل بس الأغلفة اللي التطبيق جابها. أغلفتك متتمسحش.',
  tCoversStart: (n) => `بيدوّر على ${n} غلاف…`,
  tCoversDone: (f, m) => `اتجاب ${f} غلاف${m ? `، ${m} ملقاش` : ''}`,
  tCoversCleared: (n) => `اتمسح ${n} غلاف`,
  tNoMissingCovers: 'كل أغنية عندها غلاف بالفعل',
  hideCallsHint: 'مش بتظهر في المكتبة ولا في الميكسات. تقدر ترجّعها من هنا في أي وقت.',
  tScanning: 'بيفحص الجهاز…',
  tReadingFolder: 'بيقرا المجلد…',
  tNoAudioFolder: 'مفيش ملفات صوت في المجلد ده',
  tReadingFiles: 'بيقرا الملفات…',
  tSourceRemoved: 'المصدر اتشال',
  tLibraryCleared: 'المكتبة اتمسحت',
  tPlaylistCreated: 'القائمة اتعملت',
  tNothingImported: 'مفيش حاجة اتضافت. بص على فحص الجهاز في الإعدادات.',
  tCrashCleared: 'سجل الكراش اتمسح',
  tReconnected: 'المكتبة رجعت',
  tDemoMissing: 'المكتبة التجريبية مش متاحة',
  tPlayingNext: 'بيتشغل بعد كده',
  tRemovedFromLibrary: 'اتشالت من المكتبة',
  tAddedToPlaylist: 'اتضافت للقائمة',
  tAlbumQueued: 'الألبوم اتحط في القائمة',
  tCoverFailed: 'الغلاف ده مش عارف أحمّله',
  tNoAudioSelection: 'مفيش ملفات صوت في اللي اخترته',
  tNoAccess: 'مفيش صلاحية للموسيقى',
  tNoAudioPhone: 'مفيش ملفات صوت في مكتبة التليفون',
});

Object.assign(STR.en, {
  dupSafe: 'Nothing is deleted from your phone. Removing a copy takes it out of the Venx library only, and Undo puts it back.',
  dupRemove: (n) => `Remove ${n} from the library`,
  dupKeepOne: 'Choose the copy to keep first.',
  dupUndo: 'Undo',
  dupRestored: (n) => `Put ${n} back`,
  dupOnDevice: 'On this device',
  analyseWaiting: 'Measuring waits while music plays. Pause the track and it starts on its own.',
  analyseWaitingShort: 'Waiting for playback to pause',
});
Object.assign(STR.ar, {
  dupSafe: 'مفيش حاجة بتتمسح من تليفونك. شيل النسخة بيطلعها من مكتبة Venx بس، وUndo بيرجّعها.',
  dupRemove: (n) => `شيل ${n} من المكتبة`,
  dupKeepOne: 'اختار النسخة اللي تفضل الأول.',
  dupUndo: 'رجّع',
  dupRestored: (n) => `اترجعت ${n} نسخة`,
  dupOnDevice: 'على التليفون',
  analyseWaiting: 'القياس بيستنى لحد ما الموسيقى تقف. وقّف الأغنية وهيكمّل لوحده.',
  analyseWaitingShort: 'مستني الموسيقى تقف',
});

// These keys were only ever written into the Arabic table, so English screens
// either showed Arabic or fell back to generated words. A generated word where
// the screen expects a function is what broke the duplicate review.
Object.assign(STR.en, {
  mixNewWeekSub: 'Added in the last 7 days',
  mixSimilarSub: (n) => `Close to ${n}`,
  wifiCode: 'Code',
  wifiHint: 'Open this address on the computer, then type the code below. Files land in your library.',
  wifiStop: 'Stop',
  wifiRunning: 'Running',
  wifiStopped: 'Stopped',
  wifiUnavailable: 'Wi-Fi transfer runs on the phone only',
  autoPlayHint: 'Your choice for each kind: headphones, Bluetooth. Off by default.',
  autoPlayBluetooth: 'Bluetooth',
  autoPlayOff: 'Off',
  shareStoryDone: 'Image ready',
  shareStoryFail: 'Could not make the image',
  sleepEnded: 'Sleep timer ended. Music stopped.',
  lyrAllTimed: 'Every line has a time',
  lyrTimingSaved: 'Timing saved for this track',
  lrcLoaded: 'Lyrics read from the file',
  lrcBad: 'That file is not a readable .lrc',
  mergeArtistHint: 'Pick the artist these tracks should move to.',
  mergedCount: (n) => `Changed ${n} track(s)`,
  duplicatesHint: 'The same song appearing more than once.',
  dupCount: (n) => `${n} copies`,
  dupKeep: 'Keep one, remove the rest',
  dupOpen: 'Show duplicates',
  restoreHint: 'Reads a backup file and applies it to your library.',
  restoreBad: 'That file is not a Venx backup',
  normaliseHint: 'Quiet tracks come up and loud ones come down, from a measurement of each file.',
  analyseHint: 'Measures each track once and keeps the result, so evening out has something to work from.',
  analyseDone: (d, f) => (f ? `Measured ${d}, ${f} failed` : `Measured ${d}`),
  analyseResume: 'Resume',
  analysePause: 'Pause',
  analyseUnavailable: 'Measuring runs on the phone only',
  refreshLibHint: 'Looks for new files in the folders you already allowed and adds them. Nothing is removed.',
});

Object.assign(STR.en, {
  lookupCountLib: 'These {n} tracks are already in your library. They are missing a title, artist, album or year.',
  lookupNoDownload: 'Nothing is downloaded here. It looks the missing details up online and writes them into the blank fields only.',
  lookupMissing: (fields) => `Missing: ${fields}`,
  lookupFieldTitle: 'title',
  lookupFieldArtist: 'artist',
  lookupFieldAlbum: 'album',
  lookupFieldYear: 'year',
});
Object.assign(STR.ar, {
  lookupCountLib: 'الـ{n} أغنية دي موجودة في مكتبتك بالفعل، وناقصها اسم أو فنان أو ألبوم أو سنة.',
  lookupNoDownload: 'مفيش تحميل أغاني هنا. بيدوّر على البيانات الناقصة أونلاين ويكتبها في الخانات الفاضية بس.',
  lookupMissing: (fields) => `ناقص: ${fields}`,
  lookupFieldTitle: 'الاسم',
  lookupFieldArtist: 'الفنان',
  lookupFieldAlbum: 'الألبوم',
  lookupFieldYear: 'السنة',
});

Object.assign(STR.en, {
  archiveBadge: 'Free full file',
  archiveNoFree: 'No free full file for this search. Everything above is a 30-second preview.',
  archiveSaved: 'Saved to Music/Venx and added to your library.',
  archiveSavedPrivate: 'Downloaded, but Android could not file it with your music. It is kept inside Venx.',
});
Object.assign(STR.ar, {
  archiveBadge: 'ملف كامل مجاني',
  archiveNoFree: 'مفيش ملف كامل مجاني للبحث ده. كل اللي فوق بريفيو ٣٠ ثانية.',
  archiveSaved: 'اتحفظ في Music/Venx واتضاف لمكتبتك.',
  archiveSavedPrivate: 'اتنزل، بس أندرويد ما قدرش يحطه مع موسيقاك. محفوظ جوه Venx.',
});

// A count of tracks, written the way the current language writes counts.
// Arabic has its own plural shapes, so "4 tracks" cannot be built by adding s.
// Counted nouns, in both languages. English pluralises with an s; Arabic has four
// forms - one, two, a few (3-10) and many (11+) - and a bare "n tracks" is wrong in
// three of them. Everything that shows a count goes through here.
const COUNT_AR = {
  track: ['أغنية واحدة', 'أغنيتان', 'أغانٍ', 'أغنية'],
  album: ['ألبوم واحد', 'ألبومان', 'ألبومات', 'ألبوم'],
  result: ['نتيجة واحدة', 'نتيجتان', 'نتائج', 'نتيجة'],
  playlist: ['قائمة واحدة', 'قائمتان', 'قوائم', 'قائمة'],
  folder: ['مجلد واحد', 'مجلدان', 'مجلدات', 'مجلد'],
  artist: ['فنان واحد', 'فنانان', 'فنانون', 'فنان'],
  file: ['ملف واحد', 'ملفان', 'ملفات', 'ملف'],
};
const COUNT_EN = {
  track: ['track', 'tracks'], album: ['album', 'albums'], result: ['result', 'results'],
  playlist: ['playlist', 'playlists'], folder: ['folder', 'folders'],
  artist: ['artist', 'artists'], file: ['file', 'files'],
};

export function countLabel(n, kind) {
  const num = Number(n) || 0;
  if (lang() === 'ar') {
    const f = COUNT_AR[kind];
    if (!f) return `${num.toLocaleString()}`;
    if (num === 1) return f[0];
    if (num === 2) return f[1];
    if (num >= 3 && num <= 10) return `${num} ${f[2]}`;
    return `${num} ${f[3]}`;
  }
  const f = COUNT_EN[kind];
  if (!f) return `${num.toLocaleString()} ${kind}`;
  return num === 1 ? `1 ${f[0]}` : `${num.toLocaleString()} ${f[1]}`;
}

export function tracksLabel(n) {
  const num = Number(n) || 0;
  if (lang === 'ar') {
    if (num === 1) return 'أغنية واحدة';
    if (num === 2) return 'أغنيتان';
    if (num >= 3 && num <= 10) return `${num} أغاني`;
    return `${num} أغنية`;
  }
  return num === 1 ? '1 track' : `${num.toLocaleString()} tracks`;
}

// Folders on the phone and playlists in the app are two different things, and
// every place that shows one now says which it is.
Object.assign(STR.ar, {
  newFolder: 'مجلد جديد',
  newFolderHint: 'مجلد حقيقي في Music',
  folderName: 'اسم المجلد',
  folderOnPhoneEmpty: 'مجلد فاضي',
  folderEmptyHint: 'لسه فاضي. أول أغنية تحفظها هنا هتنزل في المجلد ده على تليفونك.',
  playlistOnlyInApp: 'قائمة بس',
  saveTo: 'تحفظ فين؟',
  newFolderOption: 'مجلد جديد…',
  current: 'الحالي',
  tFolderCreated: 'اتعمل مجلد {where} على تليفونك.',
  tFolderPending: 'المجلد {where} جاهز. هيتعمل على تليفونك مع أول أغنية تحفظها فيه.',
});
Object.assign(STR.en, {
  newFolder: 'New folder',
  newFolderHint: 'A real folder in Music',
  folderName: 'Folder name',
  folderOnPhoneEmpty: 'Empty folder',
  folderEmptyHint: 'Nothing in it yet. The first song you save here lands in this folder on your phone.',
  playlistOnlyInApp: 'Playlist only',
  saveTo: 'Save to',
  newFolderOption: 'New folder…',
  current: 'current',
  tFolderCreated: 'Made {where} on your phone.',
  tFolderPending: 'The folder {where} is ready. It appears on your phone with the first song you save into it.',
});
Object.assign(STR.ar, {
  diagFirstFrame: 'أول صورة ظهرت: {ms} مللي ثانية',
  diagBootTotal: 'من أول ما كود التطبيق بيبدأ لحد ما بقى جاهز: {ms} مللي ثانية',
  diagLastTaps: 'آخر الضغطات، من اللمس لحد الصوت: {list} مللي ثانية',
});
Object.assign(STR.en, {
  diagFirstFrame: 'First frame: {ms} ms',
  diagBootTotal: 'From app code start to ready: {ms} ms',
  diagLastTaps: 'Last taps, finger to sound: {list} ms',
});
Object.assign(STR.ar, {
  bootFailTitle: 'مش قادر أفتح مكتبتك',
  bootFailBody: 'الملفات اللي على تليفونك زي ما هي، لكن فهرس التطبيق نفسه مش بيفتح. لو دوست تحت، التطبيق يمسح الفهرس ويبنيه تاني من الأغاني - مش بيمسح أي أغنية.',
  bootFailReset: 'امسح الفهرس وابدأ تاني',
  bootFailBlocked: 'فيه نسخة تانية من Venx مفتوحة. اقفلها وافتح التطبيق تاني.',
});
Object.assign(STR.en, {
  bootFailTitle: 'Your library will not open',
  bootFailBody: 'The files on your phone are untouched, but the app\'s own index is not opening. Resetting it rebuilds the index from your music - no song is deleted.',
  bootFailReset: 'Reset the index and start again',
  bootFailBlocked: 'Another copy of Venx is open. Close it and open the app again.',
});
Object.assign(STR.ar, { efPlaying: 'الأغنية دي شغالة دلوقتي. وقّفها الأول، وبعدين احفظ.' });
Object.assign(STR.en, { efPlaying: 'This track is playing. Pause it, then save.' });
Object.assign(STR.ar, {
  lyrNoteWords: 'الكلام ده متسجل لكل كلمة لوحدها، فالكلمات بتمشي مع الصوت.',
  lyrNoteLines: 'الكلام ده متسجل لكل سطر، مش لكل كلمة، فالسطر كله بينوّر مع بعضه.',
  lyrOffsetLabel: 'قدّم أو أخّر الكلام',
});
Object.assign(STR.en, {
  lyrNoteWords: 'This lyric carries a time for every word, so the words follow the voice.',
  lyrNoteLines: 'This lyric has a time for each line, not for each word, so the whole line lights up.',
  lyrOffsetLabel: 'Shift the words earlier or later',
});
Object.assign(STR.ar, { lyrOffEarlier: 'قدّم الكلام شوية', lyrOffLater: 'أخّر الكلام شوية' });
Object.assign(STR.en, { lyrOffEarlier: 'Shift the words earlier', lyrOffLater: 'Shift the words later' });
Object.assign(STR.ar, {
  lyrOffsetToast: 'التوقيت اتظبط على {v}',
  readingProgress: 'بيقرا {done} من {total}',
  foundFiles: 'لقيت {n} ملف…',
  cantPlay: 'مش قادر أشغّل "{title}". يمكن الملف اتنقل.',
  playbackErrorMsg: 'حصلت مشكلة في التشغيل: {msg}',
  playbackFailed: 'التشغيل وقف: {msg}',
  couldntOpen: 'مش قادر أفتح "{title}". جرّب توصل المكتبة تاني.',
  addedToPlaylist: 'اتضافت في {name}',
});
Object.assign(STR.en, {
  lyrOffsetToast: 'Timing shifted to {v}',
  readingProgress: 'Reading {done} of {total}',
  foundFiles: 'Found {n} files…',
  cantPlay: 'Cannot play "{title}". The file may have moved.',
  playbackErrorMsg: 'Playback problem: {msg}',
  playbackFailed: 'Playback stopped: {msg}',
  couldntOpen: 'Cannot open "{title}". Try reconnecting the library.',
  addedToPlaylist: 'Added to {name}',
});
Object.assign(STR.ar, {
  shuffleOn: 'عشوائي شغال',
  shuffleOff: 'عشوائي مقفول',
  repeatOff: 'التكرار مقفول',
  repeatQueue: 'تكرار القائمة',
  repeatOne: 'تكرار الأغنية',
  sleepAfterTrack: 'هقف بعد الأغنية دي',
  sleepTimer: 'مؤقت النوم: {n} دقيقة',
  playbackErrorPlain: 'حصلت مشكلة في التشغيل. جرّب تشغّلها تاني.',
  playbackFailedPlain: 'الأغنية دي مش بتشتغل. جرّب اللي بعدها.',
  lyricsSaved: 'الكلام اتحفظ',
  lyricsSavedTimed: 'الكلام اتحفظ مع التوقيت',
  permissionNeeded: 'محتاج إذن عشان أقرا الأغاني اللي على تليفونك',
  savedTracks: 'اتحفظوا {n} أغنية',
  namedTracks: 'اتسمّوا {n} أغنية',
  savedFew: 'اتحفظوا {n} أغاني',
  namedFew: 'اتسمّوا {n} أغاني',
});
Object.assign(STR.en, {
  shuffleOn: 'Shuffle on',
  shuffleOff: 'Shuffle off',
  repeatOff: 'Repeat off',
  repeatQueue: 'Repeat queue',
  repeatOne: 'Repeat one',
  sleepAfterTrack: 'Stopping after this track',
  sleepTimer: 'Sleep timer: {n} min',
  playbackErrorPlain: 'Something went wrong in playback. Try that track again.',
  playbackFailedPlain: 'That track will not play. Try the next one.',
  lyricsSaved: 'Lyrics saved',
  lyricsSavedTimed: 'Lyrics saved with timing',
  permissionNeeded: 'Venx needs permission to read your music',
  savedTracks: 'Saved {n} tracks',
  namedTracks: 'Named {n} tracks',
  savedFew: 'Saved {n} tracks',
  namedFew: 'Named {n} tracks',
});
Object.assign(STR.ar, { noSpaceForDownload: 'مساحة التليفون خلصت. فضّي شوية وبعدين جرّب تاني. مفيش حاجة اتحملت.' });
Object.assign(STR.en, { noSpaceForDownload: 'There is not enough free space on the phone. Free some up and try again. Nothing was downloaded.' });
Object.assign(STR.ar, { storageFull: 'مساحة التخزين في التطبيق خلصت، فالتغيير ده مش اتحفظ. امسح شوية أغاني من المكتبة أو فضّي مساحة على التليفون.' });
Object.assign(STR.en, { storageFull: 'The app has run out of storage, so that change was not saved. Remove some music from the library or free space on the phone.' });
Object.assign(STR.ar, {
  obTitle: 'هات مكتبتك كلها.',
  obLede: 'فينكس بيشغّل الموسيقى اللي عندك أصلاً، من الفولدرات بتاعتك. مفيش حاجة بتترفع، ومفيش حاجة بتتحول.',
  obChooseFolder: 'اختار فولدر',
  obPickFiles: 'أو اختار ملفات',
  obFactLocal: 'بتفضل على التليفون',
  obFactLocalNote: 'المكتبة بتتقرا من الجهاز وبتتفهرس محلياً. مفيش حاجة بتتبعت لحد.',
  obFactBig: 'متظبط لمكتبة كبيرة',
  obFactBigNote: 'آلاف الأغاني بتفضل سريعة: القائمة بتترسم بالجزء اللي بيتشاف، والأغلفة محفوظة.',
  obFactFree: 'مفيش حساب ومفيش إعلانات',
  obFactFreeNote: 'مفيش تسجيل دخول، مفيش تتبع، ومفيش قائمة ترشيحات.',
  obFoot: 'على الكمبيوتر وعلى كروم في أندرويد تقدر تشاور فينكس على فولدر مرة واحدة ويفضل متوصل.',
  obPhoneTitle: 'موسيقاك.<br><em>على التليفون ده.</em>',
  obPhoneLede: 'فينكس بيقرا الموسيقى اللي على الجهاز. مش محتاج حساب، وملفاتك مش بتترفع. الحاجة الوحيدة اللي بتخرج من التليفون هي اللي بتطلبها: البحث أو كلمات الأغنية بيتبعت معاهم الكلمة واسم الأغنية والفنان للسيرفر اللي بيرد.',
  obAllowScan: 'اسمح بالدخول وابدأ المسح',
  historyKicker: 'السجل',
  shuffleWord: 'عشوائي',
  searchPlaceholder: 'أغاني، فنانين، ألبومات',
  sortTitle: 'الاسم',
  sortArtist: 'الفنان',
  sortAlbum: 'الألبوم',
  sortAdded: 'تاريخ الإضافة',
  sortDuration: 'المدة',
  sortAscending: 'من الأصغر للأكبر',
  sortDescending: 'من الأكبر للأصغر',
  menuFav: 'ضيفه للمفضلة',
  menuUnfav: 'شيله من المفضلة',
  menuEdit: 'عدّل البيانات والغلاف',
  menuLyrics: 'الكلمات والتوقيت',
  menuPlayNext: 'شغّلها بعد دي',
  menuAddPlaylist: 'ضيفه لقائمة',
  menuGoAlbum: 'روح للألبوم',
  menuGoArtist: 'روح للفنان',
  menuRemove: 'شيله من المكتبة',
});
Object.assign(STR.en, {
  obTitle: 'Bring your whole library.',
  obLede: 'Venx plays the music you already own, straight from your folders. Nothing is uploaded, nothing is copied, nothing is converted.',
  obChooseFolder: 'Choose a folder',
  obPickFiles: 'Pick files instead',
  obFactLocal: 'Stays on this device',
  obFactLocalNote: 'Your library is read from disk and indexed locally. Nothing is sent anywhere.',
  obFactBig: 'Built for a big library',
  obFactBigNote: 'Thousands of tracks stay quick: the list is virtualised and artwork is cached.',
  obFactFree: 'No account, no ads',
  obFactFreeNote: 'No sign in, no tracking, no recommendation feed.',
  obFoot: 'On desktop and Android Chrome you can point Venx at a folder once and it stays connected.',
  obPhoneTitle: 'Your music.<br><em>This phone.</em>',
  obPhoneLede: 'Venx reads the music already on this device. No account is needed and your files are never uploaded.',
  obAllowScan: 'Allow access and scan',
  historyKicker: 'History',
  shuffleWord: 'Shuffle',
  searchPlaceholder: 'Songs, artists, albums',
  sortTitle: 'Title',
  sortArtist: 'Artist',
  sortAlbum: 'Album',
  sortAdded: 'Date added',
  sortDuration: 'Duration',
  sortAscending: 'Ascending',
  sortDescending: 'Descending',
  menuFav: 'Add to favourites',
  menuUnfav: 'Remove from favourites',
  menuEdit: 'Edit info and cover',
  menuLyrics: 'Lyrics and timing',
  menuPlayNext: 'Play next',
  menuAddPlaylist: 'Add to playlist',
  menuGoAlbum: 'Go to album',
  menuGoArtist: 'Go to artist',
  menuRemove: 'Remove from library',
});
Object.assign(STR.ar, {
  sleepEndOfTrack: 'آخر الأغنية',
  sleepOff: 'اقفل المؤقت',
  eqNoteBrowser: 'الإيكولايزر بيظبط صوت التليفون نفسه، فبيشتغل جوه التطبيق مش في تاب المتصفح. هنا الشرائط هتتحرك والصوت مش هيتغير.',
  eqNoteNoSession: 'التليفون ما اداش فينكس جلسة صوت يظبطها، فالشرائط هتتحرك بس الصوت مش هيتغير.',
  eqTurnOn: 'شغّل الإيكولايزر',
});
Object.assign(STR.en, {
  sleepEndOfTrack: 'End of track',
  sleepOff: 'Turn off timer',
  eqNoteBrowser: "The equaliser shapes the phone's own audio, so it works in the app rather than in a browser tab. In this browser the sliders will move and the sound will not change.",
  eqNoteNoSession: 'This phone did not give Venx an audio session to shape, so the sliders will move but the sound will not change.',
  eqTurnOn: 'Turn the equaliser on',
});
Object.assign(STR.ar, {
  scanFailed: 'المسح ما كملش. جرّب تاني، ولو فضل كده اقفل التطبيق وافتحه.',
  savedOne: 'اتحفظت أغنية واحدة',
  savedTwo: 'اتحفظت أغنيتين',
  namedOne: 'اتسمّت أغنية واحدة',
  namedTwo: 'اتسمّت أغنيتين',
  updOffline: 'مش قادر أوصل لصفحة التحديث. مفيش حاجة اتنزلت.',
  updEmpty: 'صفحة التحديث فاضية. مفيش حاجة اتنزلت.',
  updSize: 'الملف اللي اتنزل مش بالحجم اللي المفروض يكون. مفيش حاجة اتركبت.',
  updHash: 'الملف اللي اتنزل مش مطابق للبصمة بتاعته. مفيش حاجة اتركبت.',
  updHashMissing: 'صفحة التحديث مفيهاش بصمة للملف، فمش هقدر أتأكد منه. مفيش حاجة اتركبت.',
  updInstall: 'التنزيل خلص بس المثبّت مفتحش.',
  updPermission: 'أندرويد منع المثبّت. اسمح لفينكس إنه يثبّت تطبيقات، وبعدين جرّب تاني. الملف اتنزل ومستني.',
  updDefault: 'مش قادر أشوف لو فيه تحديث. مفيش حاجة اتغيرت.',
});
Object.assign(STR.en, {
  scanFailed: 'The scan did not finish. Try again, and if it keeps happening close the app and open it.',
  savedOne: 'Saved 1 track',
  savedTwo: 'Saved 2 tracks',
  namedOne: 'Named 1 track',
  namedTwo: 'Named 2 tracks',
  updOffline: 'Could not reach the update page. Nothing was downloaded.',
  updEmpty: 'The update page had nothing in it. Nothing was downloaded.',
  updSize: 'The download did not match the size it should be. Nothing was installed.',
  updHash: 'The download did not match its checksum. Nothing was installed.',
  updHashMissing: 'The update page has no checksum, so the download cannot be verified. Nothing was installed.',
  updInstall: 'The download finished but the installer did not open.',
  updPermission: 'Android blocked the installer. Allow Venx to install apps, then try again. The file is downloaded and waiting.',
  updDefault: 'The update could not be checked. Nothing was changed.',
});

// ---------- the audit of 20 Dec: 48 strings that never went through the table ----------
// Every one of these was written straight into markup or a sheet body, so the Arabic
// app showed English in its own menus. Grouped here rather than scattered so the next
// audit can see what was added and when.
Object.assign(STR.en, {
  kHistory: 'History', kAlbum: 'Album', kGenre: 'Genre', kArtist: 'Artist', kFolder: 'Folder', kPlaylist: 'Playlist',
  addMusic: 'Add music', chooseFolder: 'Choose a folder', staysConnected: 'Stays connected',
  pickFiles: 'Pick individual files', importPlaylistFile: 'Import a playlist file',
  scanDevice: 'Scan this device', scanDeviceNote: "Read Android's media library",
  pickedFiles: 'Picked files', droppedFolder: 'Dropped folder', droppedFiles: 'Dropped files',
  removeSourceTitle: 'Remove this source?',
  removeSourceBody: 'Venx forgets the index for this source. Your files are not touched.',
  clearLibraryTitle: 'Clear the library?',
  clearLibraryBody: 'This forgets every indexed track, playlist and cached lyric. Your audio files stay exactly where they are.',
  clearEverything: 'Clear everything',
  lastCrash: 'Last crash', clearLog: 'Clear', noCrashRecorded: 'No crash recorded since the last install.',
  newerTitle: 'This library was made with a newer Venx',
  newerBody: 'Your music, playlists and history are all still here. Install the newer version again and everything opens as it was. Nothing has been deleted.',
  play: 'Play', shuffle: 'Shuffle', more: 'More', volume: 'Volume', unknownGenre: 'Unknown genre',
  speedNormal: 'Normal (1×)', minutesN: '{n} minutes', oneHour: '1 hour',
  moveUp: 'Move up', moveDown: 'Move down', allTracks: 'All tracks',
  title: 'Title', year: 'Year', artist: 'Artist', album: 'Album', phTrackTitle: 'Track title',
  pickCover: 'Pick a cover from this phone', findCover: 'Find a cover online',
  applyWholeAlbum: 'Apply to the whole album ({album})', albumName: 'Album name',
  albumNameNote: '{n} tracks will get this album name. Nothing is written into the files.',
  back: 'Back',
  menuEdit: 'Edit info and cover', menuGoAlbum: 'Go to album', menuGoArtist: 'Go to artist',
});
Object.assign(STR.ar, {
  kHistory: 'السجل', kAlbum: 'ألبوم', kGenre: 'نوع', kArtist: 'فنان', kFolder: 'مجلد', kPlaylist: 'قائمة',
  addMusic: 'ضيف موسيقى', chooseFolder: 'اختار مجلد', staysConnected: 'بيفضل متوصل',
  pickFiles: 'اختار ملفات', importPlaylistFile: 'استورد ملف قائمة',
  scanDevice: 'افحص التليفون', scanDeviceNote: 'يقرا مكتبة الميديا من أندرويد',
  pickedFiles: 'ملفات مختارة', droppedFolder: 'مجلد مسحوب', droppedFiles: 'ملفات مسحوبة',
  removeSourceTitle: 'أشيل المصدر ده؟',
  removeSourceBody: 'فينكس بينسى فهرس المصدر ده. ملفاتك مش هتتأثر.',
  clearLibraryTitle: 'أفضّي المكتبة؟',
  clearLibraryBody: 'ده بينسى كل أغنية مفهرسة وقائمة تشغيل وكلمات متخزنة. ملفات الصوت بتاعتك هتفضل زي ما هي.',
  clearEverything: 'امسح كل حاجة',
  lastCrash: 'آخر كراش', clearLog: 'امسح', noCrashRecorded: 'مفيش كراش متسجل من آخر تثبيت.',
  newerTitle: 'المكتبة دي اتعملت بنسخة أحدث من فينكس',
  newerBody: 'مزيكتك وقوائمك وسجلك لسه هنا. ثبّت النسخة الأحدث تاني وكل حاجة هتفتح زي ما كانت. مفيش حاجة اتمسحت.',
  play: 'شغّل', shuffle: 'عشوائي', more: 'أكتر', volume: 'الصوت', unknownGenre: 'نوع غير معروف',
  speedNormal: 'عادي (1×)', minutesN: '{n} دقيقة', oneHour: 'ساعة',
  moveUp: 'اطلع', moveDown: 'انزل', allTracks: 'كل الأغاني',
  title: 'الاسم', year: 'السنة', artist: 'الفنان', album: 'الألبوم', phTrackTitle: 'اسم الأغنية',
  pickCover: 'اختار غلاف من التليفون', findCover: 'دوّر على غلاف أونلاين',
  applyWholeAlbum: 'طبّق على الألبوم كله ({album})', albumName: 'اسم الألبوم',
  albumNameNote: '{n} أغنية هتاخد اسم الألبوم ده. مفيش حاجة بتتكتب في الملفات.',
  back: 'رجوع',
  menuEdit: 'تعديل البيانات والغلاف', menuGoAlbum: 'روح للألبوم', menuGoArtist: 'روح للفنان',
});

// ---------- lyrics sheet and timing screen (audit of 20 Dec) ----------
Object.assign(STR.en, {
  lyrLooking: 'Looking for lyrics…', lyrNone: 'No lyrics found for this track.', lyrNoneYet: 'No lyrics found for this track yet.',
  lyrAdd: 'Add lyrics', lyrPlain: 'Plain text · tap to open', lyrTimedByYou: 'Timed by you',
  lyrInstrumental: 'This track is instrumental.', lyrAdjust: 'Adjust timing', lyrSetTiming: 'Set timing by tapping',
    lyrSearching: 'Searching…', lyrNoFind: 'Nothing found by that name',
  lyrPaste: 'Paste lyrics', lyrSearchAgain: 'Search again', lyrSearchByName: 'Search by name',
  lyrTimingSetByYou: 'Timing set by you', lyrSource: 'Source:', lyrOffset: 'offset', lyrSecUnit: 's', lyrSearch: 'Search lyrics',
  lyrPasteHintA: 'Paste the words, one line per line. Timestamps like', lyrPasteHintB: 'are used if they are there.',
  lyrPlaceholder: 'Lyrics…', lyrSave: 'Save lyrics', lyrSetTimingHead: 'Set timing',
  lyrSyncHint: 'Tap the button the moment each line starts', lyrTapLine: 'Tap when this line starts',
  lyrAllTimed: 'All lines timed', lyrSaveTiming: 'Save timing', pause: 'Pause',
});
Object.assign(STR.ar, {
  lyrLooking: 'بندوّر على الكلمات…', lyrNone: 'مفيش كلمات للأغنية دي.', lyrNoneYet: 'لسه مفيش كلمات للأغنية دي.',
  lyrAdd: 'ضيف كلمات', lyrPlain: 'نص عادي · دوس تفتح', lyrTimedByYou: 'موقّتة بإيدك',
  lyrInstrumental: 'الأغنية دي موسيقى بس.', lyrAdjust: 'عدّل التوقيت', lyrSetTiming: 'وقّت بالدوس',
    lyrSearching: 'بيدوّر…', lyrNoFind: 'مفيش كلام بالاسم ده',
  lyrPaste: 'الصق كلمات', lyrSearchAgain: 'دوّر تاني', lyrSearchByName: 'دوّر بالاسم',
  lyrTimingSetByYou: 'التوقيت اتعمل بإيدك', lyrSource: 'المصدر:', lyrOffset: 'إزاحة', lyrSecUnit: 'ث', lyrSearch: 'دوّر على الكلمات',
  lyrPasteHintA: 'الصق الكلمات، سطر لكل سطر. الأوقات زي', lyrPasteHintB: 'بتتقرا لو موجودة.',
  lyrPlaceholder: 'الكلمات…', lyrSave: 'احفظ الكلمات', lyrSetTimingHead: 'توقيت الكلمات',
  lyrSyncHint: 'دوس على الزرار في اللحظة اللي السطر يبدأ فيها', lyrTapLine: 'دوس لما السطر ده يبدأ',
  lyrAllTimed: 'كل السطور متوقّتة', lyrSaveTiming: 'احفظ التوقيت', pause: 'وقف',
});

// ---------- the last of the audit sweep: bridge, sources, menus ----------
Object.assign(STR.en, {
  notAndroid: 'Not running on Android', thisDevice: 'This device', selectedFiles: 'Selected files',
  importedPlaylist: 'Imported playlist', moreOptions: 'More options',
});
Object.assign(STR.ar, {
  notAndroid: 'مش شغال على أندرويد', thisDevice: 'التليفون ده', selectedFiles: 'ملفات مختارة',
  importedPlaylist: 'قائمة مستوردة', moreOptions: 'خيارات أكتر',
});

// ---------- menus, sheets, greetings and the unknown-artist placeholder ----------
Object.assign(STR.en, {
  showAllTracks: 'Show all tracks', reorderWord: 'Reorder', renameWord: 'Rename', reorderTracks: 'Reorder tracks',
  shuffleAlbum: 'Shuffle album', searchingWord: 'Searching…',
  noCoversFound: 'No covers found for that name. Try the artist and album together.',
  nothingToName: 'Nothing to name',
  everyTrackNamed: 'Every track already has an album name. Use Edit info on any track to change one.',
  nameUntagged: 'Name untagged folders',
  nameUntaggedNote: 'These folders have no album name. Name one and every track inside it gets that name at once.',
  unknownFolder: 'Unknown folder', instrumentalWord: 'Instrumental', unknownArtist: 'Unknown artist',
  savedAs: 'Saved as “{name}”',
  queueTailFailed: 'The phone could not take the rest of the queue, so next and previous may not work with the app closed.',
  queuePushFailed: 'The phone did not take the queue at all, so next and previous will not work with the app closed.',
  queueRehandFailed: 'The phone kept the old order after the shuffle, so the next track may not follow the new one with the app closed.',
  lyrNonePlain: 'No words are saved for this track.', lyrNoneInstrumental: 'This track is instrumental, no words.',
  demoLibrary: 'Demo library',
  emptyAllTagged: 'Every track already has an album name.', emptyAllCovered: 'Every track already has a cover.',
  emptyNoFav: 'Nothing is marked as a favourite yet.', emptyNothingBody: 'Nothing to show.',
  byArtist: '{title} by {artist}',
  greetLate: 'Late night', greetMorning: 'Good morning', greetAfternoon: 'Good afternoon', greetEvening: 'Good evening',
});
Object.assign(STR.ar, {
  showAllTracks: 'اعرض كل الأغاني', reorderWord: 'ترتيب', renameWord: 'غيّر الاسم', reorderTracks: 'رتّب الأغاني',
  shuffleAlbum: 'عشوائي الألبوم', searchingWord: 'بندوّر…',
  noCoversFound: 'مفيش أغلفة بالاسم ده. جرّب الفنان والألبوم مع بعض.',
  nothingToName: 'مفيش حاجة تتسمى',
  everyTrackNamed: 'كل الأغاني عندها اسم ألبوم. استخدم تعديل البيانات على أي أغنية عشان تغيّره.',
  nameUntagged: 'سمّي المجلدات اللي من غير ألبوم',
  nameUntaggedNote: 'المجلدات دي من غير اسم ألبوم. سمّي واحد وكل أغنية جواه هتاخد الاسم ده مرة واحدة.',
  unknownFolder: 'مجلد غير معروف', instrumentalWord: 'موسيقى', unknownArtist: 'فنان غير معروف',
  savedAs: 'اتحفظت باسم “{name}”',
  queueTailFailed: 'التليفون مقدرش ياخد باقي الطابور، فالتالي والسابق ممكن ميشتغلوش والتطبيق مقفول.',
  queuePushFailed: 'التليفون ماخدش الطابور خلاص، فالتالي والسابق مش هيشتغلوا والتطبيق مقفول.',
  queueRehandFailed: 'التليفون فضل على الترتيب القديم بعد الخلط، فالجاي ممكن ميمشيش على الترتيب الجديد والتطبيق مقفول.',
  lyrNonePlain: 'مفيش كلام متسجل للأغنية دي', lyrNoneInstrumental: 'الأغنية دي موسيقى، مفيش كلام',
  emptyAllTagged: 'كل الأغاني عندها اسم ألبوم خلاص.', emptyAllCovered: 'كل الأغاني عندها غلاف خلاص.',
  emptyNoFav: 'لسه مفيش حاجة متحطة في المفضلة.', emptyNothingBody: 'مفيش حاجة تتعرض.',
  byArtist: '{title} لـ {artist}',
  greetLate: 'آخر الليل', greetMorning: 'صباح الخير', greetAfternoon: 'نهارك سعيد', greetEvening: 'مسا الخير',
});

// ---------- the words a screen reader speaks ----------
Object.assign(STR.en, {
  ariaBack: 'Back', ariaOpenNp: 'Open now playing', ariaShuffle: 'Shuffle', ariaPrev: 'Previous',
  ariaPlay: 'Play', ariaNext: 'Next', ariaRepeat: 'Repeat', ariaSeek: 'Seek', ariaFav: 'Favourite',
  ariaMute: 'Mute', ariaVolume: 'Volume', ariaQueue: 'Queue', ariaNowPlaying: 'Now playing',
  ariaCloseNp: 'Close now playing', ariaMore: 'More options', ariaClose: 'Close', ariaCloseLyrics: 'Close lyrics',
  ariaEarlier: 'Earlier', ariaLater: 'Later', ariaLoading: 'Loading', ariaSort: 'Sort',
  ariaActSelect: 'Select', ariaActImport: 'Add music', ariaActSort: 'Sort', ariaActFolderNew: 'New folder', nameWord: 'Name',
});
Object.assign(STR.ar, {
  ariaBack: 'رجوع', ariaOpenNp: 'افتح المشغّل', ariaShuffle: 'عشوائي', ariaPrev: 'السابق',
  ariaPlay: 'شغّل', ariaNext: 'التالي', ariaRepeat: 'تكرار', ariaSeek: 'شريط التقديم', ariaFav: 'المفضلة',
  ariaMute: 'كتم', ariaVolume: 'الصوت', ariaQueue: 'قائمة الانتظار', ariaNowPlaying: 'اللي بيشتغل',
  ariaCloseNp: 'اقفل المشغّل', ariaMore: 'خيارات أكتر', ariaClose: 'إغلاق', ariaCloseLyrics: 'اقفل الكلمات',
  ariaEarlier: 'قدّم', ariaLater: 'أخّر', ariaLoading: 'بيحمّل', ariaSort: 'ترتيب',
  ariaActSelect: 'تحديد', ariaActImport: 'ضيف موسيقى', ariaActSort: 'ترتيب', ariaActFolderNew: 'مجلد جديد', nameWord: 'الاسم',
});

// ---------- preset names that were built from the key itself ----------
Object.assign(STR.en, {
  eqPreset_flat: 'Flat', eqPreset_bass: 'Bass', eqPreset_vocal: 'Vocal', eqPreset_rock: 'Rock', eqPreset_night: 'Night',
  preset_recent: 'Played recently', preset_most: 'Most played', preset_rest: 'Long rested', preset_added: 'Just added',
});
Object.assign(STR.ar, {
  eqPreset_flat: 'مسطّح', eqPreset_bass: 'بيس', eqPreset_vocal: 'غنا', eqPreset_rock: 'روك', eqPreset_night: 'ليل',
  preset_recent: 'اتسمعت قريب', preset_most: 'الأكتر تشغيل', preset_rest: 'مرتاحة بقالها كتير', preset_added: 'اتضاف جديد',
});

// ---------- the permission Android will no longer ask for ----------
Object.assign(STR.en, {
  permBlockedTitle: 'Venx needs your music files',
  permBlockedBody: 'Android has stopped asking. The switch lives on the app\'s own settings page: open it, choose Permissions, then allow Music and audio. Come back here and scan again.',
  permOpenSettings: 'Open Venx settings',
});
Object.assign(STR.ar, {
  permBlockedTitle: 'فينكس محتاج ملفات المزيكا',
  permBlockedBody: 'أندرويد بطّل يسأل. المفتاح بقى في إعدادات التطبيق نفسه: افتحها، اختار الأذونات، وبعدين اسمح بالمزيكا والصوت. ارجع هنا وافحص تاني.',
  permOpenSettings: 'افتح إعدادات فينكس',
});

// ---------- a file that is no longer where the library left it ----------
Object.assign(STR.en, {
  cantPlayMoved: '"{title}" is not where it was, so it cannot play. It is still in your library until you remove it.',
  removeFromLibrary: 'Remove from library',
});
Object.assign(STR.ar, {
  cantPlayMoved: '«{title}» مش في مكانه، فمش قادر أشغّله. لسه في مكتبتك لحد ما تشيله.',
  removeFromLibrary: 'شيله من المكتبة',
});

// ---------- the queue's own remove, and a lookup that never landed ----------
Object.assign(STR.en, {
  removeFromQueue: 'Remove from queue',
  lyrOffline: 'The lyrics lookup could not reach the internet. This is a connection problem, not a missing song.',
});
Object.assign(STR.ar, {
  removeFromQueue: 'شيله من القائمة',
  lyrOffline: 'بحث الكلمات ملقاش نت. دي مشكلة اتصال، مش إن الأغنية مفيهاش كلمات.',
});

// ---------- a screen that will not build says which one ----------
Object.assign(STR.en, {
  screenFailed: 'The {screen} screen could not open. Try it once more; if it happens again, tap Details and send that to me.',
});
Object.assign(STR.ar, {
  screenFailed: 'شاشة {screen} مش عايزة تفتح. جرّبها تاني، ولو حصلت تاني اضغط التفاصيل وابعتلي اللي فيها.',
});

// ---------- the three numbers that looked like one ----------
Object.assign(STR.en, {
  diagLibraryLoad: 'Library load: {ms} ms — {tracks} rows read, {usable} playable now',
  diagUpgradeKept: 'At the upgrade: {tracks} tracks, {covers} covers and {timed} timed lyric sets were kept',
});
Object.assign(STR.ar, {
  diagLibraryLoad: 'تحميل المكتبة: {ms} مللي — {tracks} صف مقروء، و{usable} جاهزة للتشغيل دلوقتي',
  diagUpgradeKept: 'وقت الترقية: اتساب {tracks} أغنية و{covers} غلاف و{timed} كلمات متوقّتة',
});

// ---------- the second half of the tap ----------
Object.assign(STR.en, {
  diagQueueReady: 'Tap to the queue being in place: {list} ms', diagTimeline: 'Session timeline - {list}',
});
Object.assign(STR.ar, {
  diagQueueReady: 'من الدوس لحد ما القائمة تبقى جاهزة: {list} مللي', diagTimeline: 'اللي في الجلسة - {list}', diagNextYes: 'فيه تالي', diagNextNo: 'مفيش تالي',
});

// ---- the last batch's strings -------------------------------------------------
// Appended as one block, in both languages, so a key cannot land in one table and not
// the other: a missing key is a blank button, and that has taken a screen down before.
Object.assign(STR.en, {
  missingBadge: 'Not found',
  missingRescan: 'Check for this file again',
  missingRowBody: 'This file is not on the phone right now. The row is kept, and nothing is removed.',
  missingRowAsk: 'Check again',
  clearQueue: 'Clear the queue',
  queueCleared: 'Queue emptied',
  diagLibraryCount: 'Tracks: {visible} shown, {hidden} hidden as recordings, {total} in the database',
});

Object.assign(STR.ar, {
  missingBadge: 'مش موجود',
  missingRescan: 'دوّر على الملف ده تاني',
  missingRowBody: 'الملف ده مش موجود على التليفون دلوقتي. السطر باقي، ومفيش حاجة اتشالت.',
  missingRowAsk: 'دوّر تاني',
  clearQueue: 'فضّي الطابور',
  queueCleared: 'الطابور اتفضّى',
  diagLibraryCount: 'الأغاني: {visible} ظاهرة، {hidden} مخفية كتسجيلات، {total} في قاعدة البيانات',
});
Object.assign(STR.ar, {
  eqBand: (hz) => `نطاق ${hz} هرتز`,
});
Object.assign(STR.en, {
  eqBand: (hz) => `${hz} Hz band`,
});
