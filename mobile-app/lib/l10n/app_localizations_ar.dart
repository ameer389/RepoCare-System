// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for Arabic (`ar`).
class AppLocalizationsAr extends AppLocalizations {
  AppLocalizationsAr([String locale = 'ar']) : super(locale);

  @override
  String get appTitle => 'RepoCare';

  @override
  String get backTooltip => 'رجوع';

  @override
  String get repoCareBrand => 'RepoCare';

  @override
  String get smartHealthcare => 'رعاية صحية ذكية';

  @override
  String get splashAiHealthBadge => 'صحة ذكية';

  @override
  String get splashTitleYourHealth => 'صحتك\n';

  @override
  String get splashTitleIntelligently => 'مفهومة\n';

  @override
  String get splashTitleUnderstood => 'بذكاء';

  @override
  String get splashDescription =>
      'تقارير المختبر وبيانات الأجهزة والرؤى الذكية في مساحة آمنة واحدة.';

  @override
  String get getStarted => 'ابدأ الآن';

  @override
  String get alreadyHaveAccount => 'لدي حساب بالفعل';

  @override
  String get splashDisclaimer =>
      'يوفر RepoCare معلومات تعليمية، وليس تشخيصًا طبيًا. استشر الطبيب دائمًا.';

  @override
  String get heartRate => 'معدل نبض القلب';

  @override
  String get beatsPerMinute => 'نبضة/دقيقة';

  @override
  String get sensorLive => 'المستشعر مباشر';

  @override
  String get loginWelcomeBack => 'مرحبًا بعودتك';

  @override
  String get loginSubtitle => 'لنطمئن على صحتك.';

  @override
  String get email => 'البريد الإلكتروني';

  @override
  String get emailHint => 'ahmed@example.com';

  @override
  String get password => 'كلمة المرور';

  @override
  String get passwordHint => 'أدخل كلمة المرور';

  @override
  String get forgotPassword => 'نسيت كلمة المرور؟';

  @override
  String get loginButton => 'تسجيل الدخول';

  @override
  String get newHere => 'جديد هنا؟';

  @override
  String get createAccount => 'إنشاء حساب';

  @override
  String get continueButton => 'متابعة';

  @override
  String registerStepLabel(int currentStep, int totalSteps) {
    return 'الخطوة $currentStep من $totalSteps';
  }

  @override
  String authStepLabel(int currentStep, int totalSteps) {
    return 'الخطوة $currentStep من $totalSteps';
  }

  @override
  String get stepAccount => 'الحساب';

  @override
  String get stepProfile => 'الملف الشخصي';

  @override
  String get stepHealth => 'الصحة';

  @override
  String get registerAccountTitle => 'معلومات الحساب';

  @override
  String get registerAccountSubtitle => 'ابدأ بالمعلومات الأساسية.';

  @override
  String get fullName => 'الاسم الكامل';

  @override
  String get fullNameHint => 'أحمد';

  @override
  String get passwordMinHint => '8 أحرف على الأقل';

  @override
  String get confirmPassword => 'تأكيد كلمة المرور';

  @override
  String get confirmPasswordHint => 'أعد إدخال كلمة المرور';

  @override
  String get secureAccountTitle => 'حساب آمن';

  @override
  String get secureAccountDescription =>
      'مشفّر أثناء التخزين والنقل. أنت المتحكم.';

  @override
  String get registerPersonalTitle => 'المعلومات الشخصية';

  @override
  String get registerPersonalSubtitle => 'تساعدنا على تخصيص الرؤى الصحية لك.';

  @override
  String get age => 'العمر';

  @override
  String get ageHint => 'أدخل العمر';

  @override
  String get yearsUnit => 'سنة';

  @override
  String get height => 'الطول';

  @override
  String get heightHint => 'أدخل الطول';

  @override
  String get centimetersUnit => 'سم';

  @override
  String get weight => 'الوزن';

  @override
  String get weightHint => 'أدخل الوزن';

  @override
  String get kilogramsUnit => 'كجم';

  @override
  String get gender => 'الجنس';

  @override
  String get female => 'أنثى';

  @override
  String get male => 'ذكر';

  @override
  String get healthProfileTitle => 'ملفك الصحي';

  @override
  String get healthProfileDescription =>
      'سنضبط النطاقات والرؤى بما يناسب جسمك.';

  @override
  String get registerHealthTitle => 'المعلومات الصحية';

  @override
  String get registerHealthSubtitle => 'يمكنك تغيير هذه المعلومات لاحقًا.';

  @override
  String get chronicConditions => 'الحالات المزمنة';

  @override
  String get selectAnyThatApply => 'اختر ما ينطبق عليك';

  @override
  String get conditionDiabetes => 'السكري';

  @override
  String get conditionHypertension => 'ارتفاع ضغط الدم';

  @override
  String get conditionHeartDisease => 'أمراض القلب';

  @override
  String get conditionKidneyDisease => 'أمراض الكلى';

  @override
  String get conditionThyroidDisorder => 'اضطراب الغدة الدرقية';

  @override
  String get conditionOther => 'أخرى';

  @override
  String get healthGoals => 'الأهداف الصحية';

  @override
  String get healthGoalsSubtitle => 'ما الذي تريد التركيز عليه؟';

  @override
  String get goalControlBloodSugar => 'التحكم بسكر الدم';

  @override
  String get goalImproveHeartHealth => 'تحسين صحة القلب';

  @override
  String get goalMonitorVitalSigns => 'متابعة العلامات الحيوية';

  @override
  String get goalUnderstandMedicalReports => 'فهم التقارير الطبية';

  @override
  String get addConditionHint => 'أضف حالتك الصحية';

  @override
  String get addConditionTooltip => 'إضافة حالة';

  @override
  String get addGoalHint => 'أضف هدفك الصحي';

  @override
  String get addGoalTooltip => 'إضافة هدف';

  @override
  String get insightsCardTitle => 'خصّص رؤاك الصحية';

  @override
  String get insightsCardDescription =>
      'نضبط تفسيرات الذكاء الاصطناعي والتنبيهات حسب ما يهمك.';

  @override
  String get consentTitle => 'بياناتك تحت تحكمك';

  @override
  String get consentDescription =>
      'يعالج RepoCare تقاريرك وقراءات الأجهزة ومحادثات الذكاء الاصطناعي بأمان. تحكمك وخصوصيتك أولًا.';

  @override
  String get processHealthData => 'معالجة البيانات الصحية';

  @override
  String get requiredLabel => 'مطلوب';

  @override
  String get processHealthDataDescription =>
      'مطلوب لتحليل التقارير وتلخيص القراءات وإنشاء الرؤى.';

  @override
  String get processHealthDataError =>
      'يرجى تفعيل معالجة البيانات الصحية للمتابعة.';

  @override
  String get shareWithCareTeam => 'المشاركة مع فريق الرعاية';

  @override
  String get optionalLabel => 'اختياري';

  @override
  String get shareWithCareTeamDescription =>
      'السماح بالمشاركة مستقبلًا مع مقدمي الرعاية الذين تختارهم.';

  @override
  String get readPrivacyPolicy => 'قراءة سياسة الخصوصية كاملة';

  @override
  String get agreeContinue => 'أوافق، متابعة';

  @override
  String get validationEmailRequired => 'يرجى إدخال البريد الإلكتروني';

  @override
  String get validationPasswordRequired => 'يرجى إدخال كلمة المرور';

  @override
  String get validationFullNameRequired => 'يرجى إدخال الاسم الكامل';

  @override
  String get validationConfirmPasswordRequired => 'يرجى تأكيد كلمة المرور';

  @override
  String get validationInvalidEmail => 'يرجى إدخال بريد إلكتروني صالح';

  @override
  String get validationPasswordsDoNotMatch => 'كلمتا المرور غير متطابقتين';

  @override
  String get authErrorInvalidEmail => 'صيغة البريد الإلكتروني غير صحيحة';

  @override
  String get authErrorUserNotFound => 'لا يوجد حساب بهذا البريد الإلكتروني';

  @override
  String get authErrorWrongPassword => 'كلمة المرور غير صحيحة';

  @override
  String get authErrorInvalidCredentials =>
      'البريد الإلكتروني أو كلمة المرور غير صحيحة';

  @override
  String get authErrorEmailAlreadyInUse =>
      'هذا البريد الإلكتروني مستخدم بالفعل';

  @override
  String get authErrorWeakPassword =>
      'كلمة المرور ضعيفة جداً. استخدم 8 أحرف على الأقل';

  @override
  String get authErrorNetworkRequestFailed =>
      'تعذر الاتصال. تحقق من الإنترنت وحاول مرة أخرى';

  @override
  String get authErrorTooManyRequests =>
      'تمت محاولات كثيرة. حاول مرة أخرى لاحقاً';

  @override
  String get authErrorDefault => 'حدث خطأ. حاول مرة أخرى';

  @override
  String get forgotPasswordTitle => 'إعادة تعيين كلمة المرور';

  @override
  String get forgotPasswordSubtitle => 'سنرسل رابط إعادة التعيين إلى بريدك.';

  @override
  String get forgotPasswordSend => 'أرسل الرابط';

  @override
  String get forgotPasswordSuccessTitle => 'تحقق من بريدك';

  @override
  String forgotPasswordSuccessBody(String email) {
    return 'أرسلنا رابط إعادة التعيين إلى $email';
  }

  @override
  String get done => 'تم';

  @override
  String get privacyPolicy => 'سياسة الخصوصية';

  @override
  String get privacyPolicyUnavailable => 'تعذّر فتح سياسة الخصوصية';

  @override
  String get emailAddressCopied => 'تم نسخ البريد الإلكتروني';

  @override
  String get showPasswordTooltip => 'إظهار كلمة المرور';

  @override
  String get hidePasswordTooltip => 'إخفاء كلمة المرور';

  @override
  String get validationAgeRequired => 'يرجى إدخال العمر.';

  @override
  String get validationAgeInvalid => 'يرجى إدخال عمر صالح.';

  @override
  String get validationHeightRequired => 'يرجى إدخال الطول.';

  @override
  String get validationHeightInvalid => 'يرجى إدخال طول صالح.';

  @override
  String get validationWeightRequired => 'يرجى إدخال الوزن.';

  @override
  String get validationWeightInvalid => 'يرجى إدخال وزن صالح.';

  @override
  String get registrationDraftIncomplete =>
      'بعض معلومات التسجيل ناقصة. يرجى مراجعة الخطوات السابقة.';

  @override
  String get registrationNotCompleted => 'تعذر إكمال التسجيل. حاول مرة أخرى.';

  @override
  String get completeRegistrationFailed => 'تعذر إنهاء التسجيل. حاول مرة أخرى.';

  @override
  String get checkingAccountStatus => 'جارٍ التحقق من حسابك...';

  @override
  String get authStartupFailed => 'نحن نجهز حسابك. يرجى المحاولة مرة أخرى.';

  @override
  String get retryButton => 'إعادة المحاولة';

  @override
  String get aiShortLabel => 'AI';

  @override
  String get home => 'الرئيسية';

  @override
  String get reports => 'التقارير';

  @override
  String get ask => 'اسأل';

  @override
  String get devices => 'الأجهزة';

  @override
  String get profile => 'الملف الشخصي';

  @override
  String get editProfile => 'تعديل الملف الشخصي';

  @override
  String get saveChanges => 'حفظ التغييرات';

  @override
  String get cancel => 'إلغاء';

  @override
  String get basicInformation => 'المعلومات الأساسية';

  @override
  String get personalDetails => 'التفاصيل الشخصية';

  @override
  String get bodyMetrics => 'قياسات الجسم';

  @override
  String get healthDetails => 'التفاصيل الصحية';

  @override
  String get allergiesAndMedications => 'الحساسيات والأدوية';

  @override
  String get profileHealthProfile => 'الملف الصحي';

  @override
  String get conditionsAndGoals => 'الحالات والأهداف';

  @override
  String get allergies => 'الحساسيات';

  @override
  String get medications => 'الأدوية';

  @override
  String get add => 'إضافة';

  @override
  String get remove => 'إزالة';

  @override
  String get enterValue => 'أدخل قيمة';

  @override
  String get profileUpdatedSuccessfully => 'تم تحديث الملف الشخصي بنجاح';

  @override
  String get unableToUpdateProfile => 'تعذر تحديث الملف الشخصي';

  @override
  String get fullNameRequired => 'الاسم الكامل مطلوب';

  @override
  String get enterValidAge => 'أدخل عمرًا صالحًا';

  @override
  String get selectGender => 'اختر الجنس';

  @override
  String get enterValidHeight => 'أدخل طولًا صالحًا';

  @override
  String get enterValidWeight => 'أدخل وزنًا صالحًا';

  @override
  String get discardChanges => 'تجاهل التغييرات؟';

  @override
  String get youHaveUnsavedChanges => 'لديك تغييرات غير محفوظة';

  @override
  String get stay => 'البقاء';

  @override
  String get discard => 'تجاهل';

  @override
  String get editProfileInfoNote =>
      'تساعد هذه المعلومات RepoCare على فهم تقاريرك ضمن سياقك الصحي. ويتم حفظها في حسابك فقط.';

  @override
  String get noChronicConditionsAdded => 'لم تتم إضافة حالات مزمنة';

  @override
  String get noHealthGoalsAdded => 'لم تتم إضافة أهداف صحية';

  @override
  String get noAllergiesAdded => 'لم تتم إضافة حساسيات';

  @override
  String get noMedicationsAdded => 'لم تتم إضافة أدوية';

  @override
  String get completeYourHealthProfile => 'أكمل ملفك الصحي';

  @override
  String get addAllergiesAndMedicationsWhenAvailable =>
      'أضف الحساسية والأدوية عند توفرها.';

  @override
  String get settings => 'الإعدادات';

  @override
  String get privacyAndConsent => 'الخصوصية والموافقة';

  @override
  String get notificationsAndAlerts => 'الإشعارات والتنبيهات';

  @override
  String get language => 'اللغة';

  @override
  String get languageEnglish => 'English';

  @override
  String get languageArabic => 'العربية';

  @override
  String get languageSystem => 'تلقائي';

  @override
  String get languageSystemHint => 'حسب لغة الجهاز';

  @override
  String get signOut => 'تسجيل الخروج';

  @override
  String get unableToLoadProfile => 'تعذر تحميل الملف الشخصي';

  @override
  String get notProvided => 'غير متوفر';

  @override
  String yearsOld(int age) {
    return '$age سنة';
  }

  @override
  String get profileNone => 'لا يوجد';

  @override
  String get profileLanguageHint => 'يغيّر لغة التطبيق بالكامل';

  @override
  String get editProfileEmailLocked => 'لا يمكن تغيير البريد الإلكتروني';

  @override
  String get goodMorning => 'صباح الخير';

  @override
  String get goodAfternoon => 'مساء الخير';

  @override
  String get goodEvening => 'مساء الخير';

  @override
  String get healthScore => 'النتيجة الصحية';

  @override
  String get notEnoughDataYet => 'لا توجد بيانات كافية بعد';

  @override
  String get uploadReportOrConnectDevice =>
      'ارفع تقريرًا أو اربط جهازًا لبناء ملخصك الصحي.';

  @override
  String get latestReadings => 'آخر القراءات';

  @override
  String get noConnectedReadingsYet => 'لا توجد قراءات متصلة بعد';

  @override
  String get connectDeviceToSeeLatestVitals =>
      'اربط جهازًا لعرض آخر قراءاتك هنا.';

  @override
  String get connectMoreDevices => 'اربط أجهزة أكثر';

  @override
  String get connectDevice => 'اربط جهازًا';

  @override
  String get quickActions => 'إجراءات سريعة';

  @override
  String get uploadReport => 'رفع تقرير';

  @override
  String get uploadReportButton => 'رفع التقرير';

  @override
  String get choosePdfOrImage => 'اختر ملف PDF أو صورة';

  @override
  String get supportedReportFileTypes => 'PDF · JPG · JPEG · PNG';

  @override
  String get pdf => 'PDF';

  @override
  String get image => 'صورة';

  @override
  String get uploadMedicalReportToSeeHere => 'ارفع تقريرًا طبيًا ليظهر هنا.';

  @override
  String get askRepoCare => 'اسأل RepoCare';

  @override
  String get mealAnalysis => 'تحليل الوجبة';

  @override
  String get topInsights => 'أهم الرؤى';

  @override
  String get viewAll => 'عرض الكل';

  @override
  String get latestReport => 'آخر تقرير';

  @override
  String get allReports => 'كل التقارير';

  @override
  String get noReportsYet => 'لا توجد تقارير بعد';

  @override
  String get uploadMedicalReportToSeeInsights =>
      'ارفع تقريرًا طبيًا لعرض التحليلات هنا.';

  @override
  String get comingSoon => 'قريبًا';

  @override
  String get retry => 'إعادة المحاولة';

  @override
  String get completed => 'مكتمل';

  @override
  String get processing => 'قيد المعالجة';

  @override
  String get failed => 'فشل';

  @override
  String get unsupported => 'غير مدعوم';

  @override
  String get completeBloodCount => 'تعداد الدم الكامل';

  @override
  String get liverFunction => 'وظائف الكبد';

  @override
  String get kidneyFunction => 'وظائف الكلى';

  @override
  String get lipidProfile => 'دهون الدم';

  @override
  String get bloodGlucose => 'سكر الدم';

  @override
  String get mixedReport => 'تقرير متعدد';

  @override
  String get mixedMultipleTests => 'مختلط / عدة فحوصات';

  @override
  String get reportType => 'نوع التقرير';

  @override
  String get chooseClosestReportType =>
      'اختر النوع الأقرب. سيكتشف RepoCare محتوى التقرير الفعلي أثناء المعالجة.';

  @override
  String get reportDate => 'تاريخ التقرير';

  @override
  String get reportDateHelper => 'تاريخ إجراء الفحص أو إصدار التقرير.';

  @override
  String get selectDate => 'اختر التاريخ';

  @override
  String get reportName => 'اسم التقرير';

  @override
  String get reportNameHint => 'مثال: التقرير السنوي للمختبر';

  @override
  String get chooseFile => 'اختر ملفًا';

  @override
  String get changeFile => 'تغيير الملف';

  @override
  String get removeFile => 'إزالة الملف';

  @override
  String get reportUploadPrivacyNote =>
      'تتم معالجة تقريرك بأمان لاستخراج المعلومات الصحية المدعومة.';

  @override
  String get reportUploadedSuccessfully => 'تم رفع التقرير بنجاح.';

  @override
  String get processingHasStarted => 'بدأت المعالجة.';

  @override
  String get reportUploadedSuccessfullyProcessingStarted =>
      'تم رفع التقرير بنجاح وبدأت معالجته.';

  @override
  String get unableToUploadReport => 'تعذر رفع التقرير.';

  @override
  String get unableToUploadReportTryAgain => 'تعذر رفع التقرير. حاول مرة أخرى.';

  @override
  String get pleaseSelectSupportedFile => 'يرجى اختيار ملف مدعوم.';

  @override
  String get pleaseSelectPdfJpgJpegPngFile =>
      'يرجى اختيار ملف PDF أو JPG أو JPEG أو PNG.';

  @override
  String get pleaseSelectReportType => 'يرجى اختيار نوع التقرير.';

  @override
  String get pleaseSelectReportDate => 'يرجى اختيار تاريخ التقرير.';

  @override
  String get futureDatesNotAllowed => 'لا يُسمح بالتواريخ المستقبلية.';

  @override
  String get fileTooLarge => 'الملف المحدد كبير جدًا.';

  @override
  String get unableToLoadReports => 'تعذر تحميل التقارير.';

  @override
  String get reportResults => 'نتائج التقرير';

  @override
  String get reportDetails => 'تفاصيل التقرير';

  @override
  String get detectedPanels => 'الأقسام المكتشفة';

  @override
  String get biomarkerResults => 'نتائج المؤشرات الحيوية';

  @override
  String get value => 'القيمة';

  @override
  String get referenceRange => 'النطاق المرجعي';

  @override
  String get normal => 'طبيعي';

  @override
  String get high => 'مرتفع';

  @override
  String get low => 'منخفض';

  @override
  String get notAvailable => 'غير متوفر';

  @override
  String get referenceNotAvailable => 'النطاق المرجعي غير متوفر';

  @override
  String get processingYourReport => 'جارٍ معالجة تقريرك';

  @override
  String get yourReportIsStillBeingProcessed => 'لا يزال تقريرك قيد المعالجة.';

  @override
  String get unableToLoadReport => 'تعذر تحميل التقرير';

  @override
  String get insights => 'التحليلات الذكية';

  @override
  String get insightsUnavailableYet => 'التحليلات الذكية غير متوفرة حاليًا.';

  @override
  String get recommendedFollowUp => 'المتابعة الموصى بها';

  @override
  String get askRepoCareAi => 'اسأل RepoCare AI';

  @override
  String get biomarkerDetails => 'تفاصيل المؤشر الحيوي';

  @override
  String get biomarkerNotFound => 'لم يتم العثور على المؤشر الحيوي';

  @override
  String get reference => 'النطاق المرجعي';

  @override
  String get lastTest => 'آخر فحص';

  @override
  String get whyThisMatters => 'لماذا هذا مهم';

  @override
  String get askAboutThis => 'اسأل عن هذا';

  @override
  String get noAdditionalBiomarkerInfo =>
      'لا توجد معلومات إضافية متوفرة لهذا المؤشر حاليًا.';

  @override
  String get unsupportedReportDescription =>
      'لا يحتوي هذا التقرير على لوحة مختبرية مدعومة حاليًا.';

  @override
  String get reportProcessingFailed => 'فشلت معالجة التقرير';

  @override
  String get retryProcessing => 'إعادة المحاولة';

  @override
  String get retrying => 'جارٍ إعادة المحاولة';

  @override
  String get unableToRetryReport => 'تعذرت إعادة محاولة معالجة التقرير';

  @override
  String get deleteReport => 'حذف التقرير';

  @override
  String get deleteReportQuestion => 'حذف التقرير؟';

  @override
  String get deleteReportConfirmation =>
      'سيتم حذف هذا التقرير والبيانات المرتبطة به نهائيًا، ولا يمكن التراجع عن هذا الإجراء.';

  @override
  String get delete => 'حذف';

  @override
  String get deleting => 'جارٍ الحذف';

  @override
  String get reportDeletedSuccessfully => 'تم حذف التقرير بنجاح.';

  @override
  String get unableToDeleteReport => 'تعذر حذف التقرير';

  @override
  String get viewOriginalReport => 'عرض التقرير الأصلي';

  @override
  String get originalReport => 'التقرير الأصلي';

  @override
  String get unableToLoadOriginalReport => 'تعذر تحميل التقرير الأصلي';

  @override
  String get unsupportedFileType => 'نوع الملف غير مدعوم';

  @override
  String get fileNotFound => 'الملف غير موجود';

  @override
  String get tryAgain => 'حاول مرة أخرى.';

  @override
  String get unableToLoadDashboard => 'تعذر تحميل لوحة المعلومات';

  @override
  String get unableToLoadLatestReadings => 'تعذر تحميل آخر القراءات';

  @override
  String get glucose => 'السكر';

  @override
  String get spo2 => 'الأكسجين';

  @override
  String get stressLevel => 'التوتر';

  @override
  String get heartRateDashboard => 'معدل النبض';

  @override
  String get latestSummary => 'آخر ملخص';

  @override
  String get noInsightsYet => 'لا توجد رؤى بعد';

  @override
  String get dashboardFallbackName => 'بك';

  @override
  String get reportActionSubtitle => 'تقرير';

  @override
  String get analysisActionSubtitle => 'تحليل';

  @override
  String get alerts => 'التنبيهات';

  @override
  String get noAlertsYet => 'لا توجد تنبيهات بعد';

  @override
  String get youAreAllCaughtUp => 'أنت مطّلع على كل شيء.';

  @override
  String get unableToLoadAlerts => 'تعذّر تحميل التنبيهات';

  @override
  String get dismiss => 'إخفاء';

  @override
  String get medium => 'متوسط';

  @override
  String get unread => 'غير مقروء';

  @override
  String get read => 'مقروء';

  @override
  String get viewReport => 'عرض التقرير';

  @override
  String get dismissed => 'تم التجاهل';

  @override
  String get unknown => 'غير معروف';

  @override
  String get alertActions => 'إجراءات التنبيه';

  @override
  String get dismissAlertQuestion => 'إخفاء التنبيه؟';

  @override
  String get dismissAlertConfirmation =>
      'لن يظهر هذا التنبيه في قائمة التنبيهات بعد إخفائه.';

  @override
  String get unableToUpdateAlert => 'تعذّر تحديث التنبيه. حاول مرة أخرى.';

  @override
  String get trends => 'الاتجاهات الصحية';

  @override
  String get dashboardHealthTrends => 'الاتجاهات الصحية';

  @override
  String get dashboardTrendsViewAll => 'عرض الكل';

  @override
  String get dashboardTrendsEmptyTitle => 'لا توجد اتجاهات صحية بعد.';

  @override
  String get dashboardTrendsEmptyExplanation =>
      'ستظهر الاتجاهات عند توفر نتائج قابلة للمقارنة لنفس المؤشر في تقارير متعددة.';

  @override
  String get trendViewTrends => 'عرض الاتجاهات';

  @override
  String get trendStable => 'مستقر';

  @override
  String get trendFluctuating => 'متذبذب';

  @override
  String get trendNoTrendsYet => 'لا توجد اتجاهات بعد';

  @override
  String get trendEmptyExplanation =>
      'تظهر الاتجاهات بعد توفر قراءات أو تقارير صالحة ومتكررة على مدى فترة زمنية. قد لا يكفي تقرير واحد.';

  @override
  String get trendUnableToLoad => 'تعذّر تحميل الاتجاهات';

  @override
  String get trendNoLongerAvailable => 'لم يعد هذا الاتجاه متاحًا';

  @override
  String get trendTapChartPoint => 'المس نقطة لعرض تاريخها وقيمتها.';

  @override
  String get trendHistory => 'السجل';

  @override
  String get heartHealthScore => 'النتيجة الصحية';

  @override
  String get heartScoreDisclaimer =>
      'تستند هذه الدرجة إلى عوامل محددة متاحة. ليست تقييماً طبياً شاملاً أو تشخيصاً، ولا تغني عن استشارة المختص.';

  @override
  String get heartScoreViewDetails => 'عرض التفاصيل';

  @override
  String get heartScoreBreakdown => 'تفصيل الدرجة';

  @override
  String get heartStatusGood => 'لا توجد مؤشرات تستدعي الانتباه';

  @override
  String get heartStatusAttention => 'توجد نتائج تستدعي الانتباه';

  @override
  String get heartStatusIncomplete => 'بيانات الحالة غير مكتملة';

  @override
  String get heartStatusUnknown => 'الحالة غير متاحة';

  @override
  String get heartScoreBmi => 'مؤشر كتلة الجسم';

  @override
  String get heartScoreLipids => 'دهون الدم';

  @override
  String get heartScoreGlucose => 'سكر الدم';

  @override
  String get heartScoreUsed => 'محتسب';

  @override
  String get heartScoreComponentUnavailable => 'غير متاح';

  @override
  String get heartScoreReasonAge =>
      'الدرجة متاحة للبالغين من عمر ٢٠ عاماً فما فوق.';

  @override
  String get heartScoreReasonProfile =>
      'يلزم استكمال بيانات الملف الشخصي لهذا العامل.';

  @override
  String get heartScoreReasonBmi =>
      'نطاق مؤشر كتلة الجسم الحالي غير مستخدم في هذه الدرجة.';

  @override
  String get heartScoreReasonRecent =>
      'لا تتوفر نتيجة حديثة قابلة للاستخدام لهذا العامل.';

  @override
  String get heartScoreReasonScorable =>
      'لا يمكن استخدام أحدث نتيجة لحساب هذه الدرجة.';

  @override
  String get heartScoreReasonUnknown => 'هذا العامل غير متاح للدرجة.';

  @override
  String get heartScoreAttentionItems => 'نتائج تستدعي الانتباه';

  @override
  String get heartScoreReportAttention => 'نتائج التقرير التي تستدعي الانتباه';

  @override
  String get heartScoreEvidenceUnavailable => 'تفاصيل المؤشرات غير متاحة';

  @override
  String get heartScoreLatestSummary => 'الملخص الأخير';

  @override
  String get heartScoreMissingInformation => 'بيانات ناقصة';

  @override
  String get heartScoreViewProfile => 'عرض الملف الشخصي';

  @override
  String get heartScoreError => 'تعذّر تحميل النتيجة الصحية';

  @override
  String get devicesHealthSources => 'مصادر البيانات الصحية';

  @override
  String get devicesHealthSourcesSubtitle =>
      'اربط مصدرًا لإضافة قراءاته إلى RepoCare.';

  @override
  String get devicesInformationalNotice =>
      'قراءات الأجهزة لأغراض معلوماتية ولا تغني عن الاستشارة الطبية.';

  @override
  String get devicesSubtitle =>
      'اربط مصادر بياناتك الصحية لتظهر قراءاتها في RepoCare';

  @override
  String devicesConnectedCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count مصدر متصل',
      many: '$count مصدرًا متصلًا',
      few: '$count مصادر متصلة',
      two: 'مصدران متصلان',
      one: 'مصدر واحد متصل',
    );
    return '$_temp0';
  }

  @override
  String deviceStatusLineConnected(String time) {
    return 'متصل · آخر مزامنة $time';
  }

  @override
  String get deviceStatusLineNotSynced => 'متصل · لم تتم المزامنة بعد';

  @override
  String get deviceStatusLineReconnect => 'يحتاج إعادة ربط';

  @override
  String get deviceStatusLineDisconnected =>
      'منقطع · أعد الربط لاستئناف المزامنة';

  @override
  String get deviceProvidesGoogleHealth => 'النبض، النوم، الخطوات…';

  @override
  String get deviceProvidesRepoCareBand => 'النبض، الأكسجين، الحرارة';

  @override
  String get deviceProvidesGlucoseInsights => 'قراءات الجلوكوز';

  @override
  String get deviceBandComingSoonLine => 'الإقران متاح في تحديث قادم';

  @override
  String get unableToLoadDevices => 'تعذر تحميل حالة الأجهزة.';

  @override
  String get googleHealthTitle => 'Google Health';

  @override
  String get googleHealthSubtitle => 'Fitbit';

  @override
  String get googleHealthDescription =>
      'زامن البيانات الصحية المدعومة من حساب Fitbit الخاص بك.';

  @override
  String get repoCareBandTitle => 'سوار RepoCare';

  @override
  String get repoCareBandSubtitle => 'بلوتوث';

  @override
  String get repoCareBandDescription =>
      'اتصل بسوار RepoCare لعرض معدل النبض وتقدير SpO₂ وحرارة جلد المعصم وتقدير التوتر.';

  @override
  String get deviceStatusNotConnected => 'غير متصل';

  @override
  String get deviceStatusConnected => 'متصل';

  @override
  String get deviceStatusSynced => 'تمت المزامنة';

  @override
  String get deviceStatusDisconnected => 'منقطع';

  @override
  String get deviceStatusLowBattery => 'بطارية منخفضة';

  @override
  String get deviceStatusUnknown => 'الحالة غير معروفة';

  @override
  String get deviceStatusUnavailable => 'الحالة غير متاحة';

  @override
  String deviceLastSynced(String dateTime) {
    return 'آخر مزامنة $dateTime';
  }

  @override
  String deviceBatteryLevel(int level) {
    return 'البطارية $level٪';
  }

  @override
  String get deviceStatusChecking => 'جارٍ التحقق من الحالة…';

  @override
  String get deviceDetailsProvides => 'ما يوفره';

  @override
  String get deviceDetailsHowItWorks => 'كيف يعمل';

  @override
  String get deviceConnectionNotAvailableYet =>
      'سيتوفر ربط هذا المصدر في تحديث قادم.';

  @override
  String get deviceDataSteps => 'الخطوات';

  @override
  String get deviceDataSleep => 'النوم';

  @override
  String get deviceDataHeartRateVariability => 'تقلب معدل النبض';

  @override
  String get deviceDataWristTemperature => 'حرارة المعصم';

  @override
  String get googleHealthAvailabilityNote =>
      'تعتمد البيانات المتاحة على جهاز Fitbit وحساب Google الخاص بك.';

  @override
  String get googleHealthStep1 => 'سجّل الدخول بحساب Google الخاص بك.';

  @override
  String get googleHealthStep2 =>
      'اختر البيانات الصحية التي تريد مشاركتها مع RepoCare.';

  @override
  String get googleHealthStep3 =>
      'يزامن RepoCare البيانات التي تختار مشاركتها فقط.';

  @override
  String get googleHealthConnect => 'ربط Google Health';

  @override
  String get repoCareBandStep1 => 'اشحن السوار وفعّل البلوتوث في هاتفك.';

  @override
  String get repoCareBandStep2 =>
      'اضغط توصيل السوار واسمح بالوصول إلى البلوتوث. لا حاجة للإقران من الإعدادات.';

  @override
  String get repoCareBandStep3 =>
      'لقياس النبض وSpO₂، ضع طرف إصبعك برفق على المستشعر وحافظ على الثبات.';

  @override
  String get repoCareBandPair => 'توصيل السوار';

  @override
  String get deviceStatusReconnectRequired => 'يلزم إعادة الربط';

  @override
  String get googleHealthAccountTitle => 'حساب Google Health';

  @override
  String googleHealthConnectedSince(String date) {
    return 'متصل منذ $date';
  }

  @override
  String get googleHealthSharedWithRepoCare => 'تمت مشاركته مع RepoCare';

  @override
  String get googleHealthScopeActivity => 'النشاط واللياقة';

  @override
  String get googleHealthScopeHealthMetrics => 'المؤشرات الصحية';

  @override
  String get googleHealthScopeSleep => 'النوم';

  @override
  String get googleHealthProvenanceNote =>
      'تأتي البيانات من جهاز Fitbit عبر Google Health، ويتم تمييز الإدخالات اليدوية.';

  @override
  String get googleHealthSyncTitle => 'المزامنة';

  @override
  String get googleHealthNeverSynced => 'لم تتم المزامنة بعد';

  @override
  String get googleHealthSyncUpToDate => 'محدّثة';

  @override
  String get googleHealthSyncPartial => 'مزامنة جزئية';

  @override
  String get googleHealthSyncPartialHint =>
      'لا تزال بعض البيانات قيد المزامنة. زامِن مرة أخرى للمتابعة.';

  @override
  String get googleHealthSyncNow => 'زامِن الآن';

  @override
  String get googleHealthSyncDone => 'اكتملت المزامنة.';

  @override
  String get googleHealthSyncDonePartial =>
      'تمت مزامنة جزء من بياناتك. زامِن مرة أخرى بعد دقيقة للمتابعة.';

  @override
  String get googleHealthSyncSkipped => 'البيانات محدّثة بالفعل.';

  @override
  String googleHealthSyncThrottled(int seconds) {
    return 'يرجى الانتظار $seconds ثانية قبل المزامنة مرة أخرى.';
  }

  @override
  String get googleHealthSyncThrottledShort =>
      'يرجى الانتظار قليلًا قبل المزامنة مرة أخرى.';

  @override
  String get googleHealthSyncInProgress =>
      'هناك مزامنة قيد التشغيل. حاول مرة أخرى بعد قليل.';

  @override
  String get googleHealthSyncProviderUnavailable =>
      'خدمة Google Health غير متاحة مؤقتًا، جرّب لاحقًا.';

  @override
  String get googleHealthSyncNetworkError =>
      'تعذّر الوصول إلى RepoCare. تحقّق من اتصالك وحاول مرة أخرى.';

  @override
  String get googleHealthSyncFailed => 'تعذّرت المزامنة. حاول مرة أخرى.';

  @override
  String get googleHealthReconnectNotice =>
      'انتهت صلاحية الوصول إلى Google Health أو أُزيل. أعد الربط لمتابعة المزامنة.';

  @override
  String get googleHealthYourData => 'بياناتك الصحية';

  @override
  String get googleHealthNoDataYet =>
      'لم تتم مزامنة أي بيانات صحية بعد. اضغط «زامِن الآن» لجلب بيانات Fitbit.';

  @override
  String get googleHealthOtherData => 'أنواع بيانات أخرى';

  @override
  String get googleHealthValueUnavailable => 'تعذّر تحميل أحدث قيمة';

  @override
  String get googleHealthNoRecentValue => 'لا توجد قيمة حديثة. زامِن للتحديث.';

  @override
  String get googleHealthAvailabilityNoData => 'لا توجد بيانات بعد';

  @override
  String get googleHealthAvailabilityUnknown => 'لم تُزامَن بعد';

  @override
  String get googleHealthAvailabilityNotGranted => 'غير مُشارَك';

  @override
  String get googleHealthAvailabilityUnsupported => 'غير مدعوم';

  @override
  String get googleHealthAvailabilityError => 'خطأ في المزامنة';

  @override
  String get healthOriginWearable => 'جهاز قابل للارتداء';

  @override
  String get healthOriginManual => 'إدخال يدوي';

  @override
  String get healthOriginPhone => 'الهاتف';

  @override
  String get healthOriginGoogleHealth => 'Google Health';

  @override
  String get googleHealthToday => 'اليوم';

  @override
  String get googleHealthYesterday => 'أمس';

  @override
  String googleHealthDayAtTime(String day, String time) {
    return '$day، $time';
  }

  @override
  String get googleHealthHourlyAverage => 'متوسط الساعة';

  @override
  String googleHealthDuration(int hours, int minutes) {
    return '$hours س $minutes د';
  }

  @override
  String googleHealthDurationMinutes(int minutes) {
    return '$minutes د';
  }

  @override
  String get googleHealthMetricSteps => 'الخطوات';

  @override
  String get googleHealthMetricDistance => 'المسافة';

  @override
  String get googleHealthMetricActiveZoneMinutes => 'دقائق المنطقة النشطة';

  @override
  String get googleHealthMetricActiveMinutes => 'الدقائق النشطة';

  @override
  String get googleHealthMetricTotalCalories => 'السعرات المحروقة';

  @override
  String get googleHealthMetricActiveCalories => 'السعرات النشطة';

  @override
  String get googleHealthMetricFloors => 'الطوابق';

  @override
  String get googleHealthMetricElevationGain => 'الارتفاع المكتسب';

  @override
  String get googleHealthMetricExercise => 'التمارين';

  @override
  String get googleHealthMetricHeartRate => 'معدل ضربات القلب';

  @override
  String get googleHealthMetricRestingHeartRate =>
      'معدل ضربات القلب أثناء الراحة';

  @override
  String get googleHealthMetricHrv => 'تقلّب معدل ضربات القلب';

  @override
  String get googleHealthMetricSpo2 => 'تشبّع الأكسجين (SpO₂)';

  @override
  String get googleHealthMetricRespiratoryRate => 'معدل التنفس';

  @override
  String get googleHealthMetricVo2Max => 'اللياقة القلبية (VO₂ max)';

  @override
  String get googleHealthMetricSleep => 'النوم';

  @override
  String get googleHealthMetricSleepTemperature => 'درجة الحرارة الليلية';

  @override
  String get googleHealthMetricWeight => 'الوزن';

  @override
  String get googleHealthMetricBodyFat => 'نسبة الدهون';

  @override
  String get googleHealthMetricHeight => 'الطول';

  @override
  String get googleHealthMetricCoreTemperature => 'درجة حرارة الجسم';

  @override
  String get googleHealthMetricGlucose => 'سكر الدم';

  @override
  String get unitSteps => 'خطوة';

  @override
  String get unitKilometers => 'كم';

  @override
  String get unitMinutes => 'دقيقة';

  @override
  String get unitKilocalories => 'سعرة';

  @override
  String get unitFloors => 'طوابق';

  @override
  String get unitMeters => 'م';

  @override
  String get unitMilliseconds => 'م.ث';

  @override
  String get unitPercent => '%';

  @override
  String get unitBreathsPerMinute => 'نفس/دقيقة';

  @override
  String get unitCelsius => '°م';

  @override
  String get unitVo2Max => 'مل/كغ/دقيقة';

  @override
  String get unitKilograms => 'كغ';

  @override
  String get unitCentimeters => 'سم';

  @override
  String get googleHealthConnectingHint =>
      'أكمل الربط في المتصفح، ثم عُد إلى RepoCare.';

  @override
  String get googleHealthNoticeConnected => 'تم ربط Google Health.';

  @override
  String get googleHealthNoticeDenied =>
      'تم إلغاء التفويض. يمكنك الربط في أي وقت.';

  @override
  String get googleHealthNoticeAccountNotLinked =>
      'حساب Google هذا غير مُعدّ لـ Google Health بعد. أعدّ جهاز Fitbit في تطبيق Fitbit ثم حاول مرة أخرى.';

  @override
  String get googleHealthNoticeAlreadyLinked =>
      'حساب Google Health هذا مرتبط بالفعل بحساب RepoCare آخر.';

  @override
  String get googleHealthNoticeInsufficientScope =>
      'لم تتم مشاركة أي بيانات صحية. اربط مرة أخرى واسمح بالوصول إلى بياناتك الصحية.';

  @override
  String get googleHealthNoticeInvalidState =>
      'انتهت صلاحية طلب الربط. حاول مرة أخرى.';

  @override
  String get googleHealthNoticeConnectFailed =>
      'تعذّر ربط Google Health. حاول مرة أخرى.';

  @override
  String get googleHealthNoticeBrowserUnavailable =>
      'تعذّر فتح المتصفح. حاول مرة أخرى.';

  @override
  String get googleHealthNoticeSessionExpired =>
      'انتهت صلاحية الجلسة. سجّل الخروج ثم سجّل الدخول مرة أخرى، ثم حاول مجددًا.';

  @override
  String get googleHealthNoticeDisconnected =>
      'تم فصل Google Health. بقيت بياناتك المُزامَنة في RepoCare.';

  @override
  String get googleHealthNoticeDisconnectFailed =>
      'تعذّر فصل Google Health. حاول مرة أخرى.';

  @override
  String get googleHealthDisconnect => 'فصل';

  @override
  String get googleHealthDisconnectTitle => 'فصل Google Health؟';

  @override
  String get googleHealthDisconnectMessage =>
      'سيتوقف RepoCare عن المزامنة ويزيل وصوله إلى بيانات Google Health. تبقى البيانات الصحية التي تمت مزامنتها في RepoCare.';

  @override
  String get googleHealthReconnect => 'إعادة ربط Google Health';

  @override
  String get chatSubtitle => 'بياناتك الصحية ومعرفة طبية موثوقة';

  @override
  String get chatNew => 'محادثة جديدة';

  @override
  String get chatHistory => 'سجل المحادثات';

  @override
  String get chatHistorySubtitle => 'محادثاتك السابقة مع RepoCare';

  @override
  String chatConversationCount(int count) {
    final intl.NumberFormat countNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String countString = countNumberFormat.format(count);

    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$countString محادثة',
      many: '$countString محادثة',
      few: '$countString محادثات',
      two: 'محادثتان',
      one: 'محادثة واحدة',
      zero: 'لا توجد محادثات',
    );
    return '$_temp0';
  }

  @override
  String chatTimestampToday(String time) {
    return 'اليوم، $time';
  }

  @override
  String chatTimestampYesterday(String time) {
    return 'أمس، $time';
  }

  @override
  String get chatDelete => 'حذف المحادثة';

  @override
  String get chatConfirmDelete => 'هل تريد حذف هذه المحادثة نهائياً؟';

  @override
  String get chatDeleteFailed => 'تعذر حذف المحادثة.';

  @override
  String get chatSend => 'إرسال';

  @override
  String get chatTyping => 'يعد RepoCare رداً...';

  @override
  String get chatPlaceholder => 'اسأل عن بياناتك الصحية...';

  @override
  String get chatEmpty => 'ماذا تود أن تسأل؟';

  @override
  String get chatNoHistory => 'لا توجد محادثات سابقة.';

  @override
  String get chatHistoryError => 'تعذر تحميل المحادثات.';

  @override
  String get chatUntitled => 'محادثة جديدة';

  @override
  String get chatSources => 'مصادر من بياناتك';

  @override
  String get chatSuggested => 'جرّب أن تسأل';

  @override
  String get chatSuggestionReport => 'اشرح لي آخر تقرير';

  @override
  String get chatSuggestionScore => 'ماذا تعني نتيجتي الصحية؟';

  @override
  String get chatCharacters => 'الأحرف';

  @override
  String get chatCheckStatus => 'تحقق من حالة المحادثة';

  @override
  String get chatAuthError =>
      'انتهت جلسة تسجيل الدخول. يرجى تسجيل الدخول مجدداً.';

  @override
  String get chatMissing => 'هذه المحادثة لم تعد متاحة.';

  @override
  String get chatValidation => 'راجع سؤالك وحاول مجدداً.';

  @override
  String get chatCapacity =>
      'بلغت هذه المحادثة الحد الأقصى. ابدأ محادثة جديدة.';

  @override
  String get chatGenerationError => 'تعذر على RepoCare إنشاء رد. حاول مجدداً.';

  @override
  String get chatTimeout =>
      'استغرق الرد وقتاً أطول من المتوقع. تحقق من المحادثة قبل المحاولة مجدداً.';

  @override
  String get chatNetworkError =>
      'انقطع الاتصال. تحقق من المحادثة قبل المحاولة مجدداً.';

  @override
  String get chatUnknownError => 'حدث خطأ. تم الاحتفاظ بسؤالك هنا لاستعادته.';

  @override
  String get chatDisclaimer =>
      'معلومات تعليمية فقط. استشر طبيباً للحصول على نصيحة طبية.';

  @override
  String chatBiomarkerHighQuestion(String biomarker) {
    return 'ماذا تعني نتيجة $biomarker المرتفعة في تقريري؟';
  }

  @override
  String chatBiomarkerLowQuestion(String biomarker) {
    return 'ماذا تعني نتيجة $biomarker المنخفضة في تقريري؟';
  }

  @override
  String chatBiomarkerResultQuestion(String biomarker) {
    return 'ماذا تعني نتيجة $biomarker في تقريري؟';
  }

  @override
  String get chatReportQuestion => 'اشرح لي نتائج هذا التقرير الطبي بشكل أوسع.';

  @override
  String chatGreeting(String name) {
    return 'أهلًا $name،\nكيف يمكنني مساعدتك اليوم؟';
  }

  @override
  String get chatGreetingNoName => 'أهلًا بك،\nكيف يمكنني مساعدتك اليوم؟';

  @override
  String get chatCapabilityReports => 'تقاريرك';

  @override
  String get chatCapabilityReadings => 'قراءاتك';

  @override
  String get chatCapabilitySources => 'مصادر موثوقة';

  @override
  String get chatSuggestionMeal => 'ما رأيك في وجبتي الأخيرة؟';

  @override
  String get chatSuggestionHeartRate => 'كيف كانت قراءات نبضي؟';

  @override
  String chatReportName(String name) {
    return 'تقرير $name';
  }

  @override
  String get chatHintReportGeneric => 'تقاريرك المرفوعة';

  @override
  String chatHintScore(int score) {
    final intl.NumberFormat scoreNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String scoreString = scoreNumberFormat.format(score);

    return 'صحة القلب · $scoreString من 100';
  }

  @override
  String get chatHintScoreGeneric => 'صحة القلب';

  @override
  String chatHintMeal(int calories) {
    final intl.NumberFormat caloriesNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String caloriesString = caloriesNumberFormat.format(calories);

    return 'آخر وجبة ≈ $caloriesString سعرة';
  }

  @override
  String get chatHintMealGeneric => 'من تحليلات وجباتك';

  @override
  String get chatHintHeartRate => 'من قراءات سوارك';

  @override
  String chatContextBasedOn(String label) {
    return 'يستند إلى $label';
  }

  @override
  String chatContextBasedOnReport(String name) {
    return 'يستند إلى تقرير $name';
  }

  @override
  String get chatContextReportGeneric => 'يستند إلى تقريرك';

  @override
  String get chatCopyReply => 'نسخ الرد';

  @override
  String get chatReplyCopied => 'تم نسخ الرد';

  @override
  String get chatFollowUpSimpler => 'اشرح ذلك بشكل أبسط';

  @override
  String get chatFollowUpDoctor => 'ماذا أسأل طبيبي عن هذا؟';

  @override
  String get chatHistoryToday => 'اليوم';

  @override
  String get chatHistoryYesterday => 'أمس';

  @override
  String get chatHistoryPrevious7Days => 'آخر 7 أيام';

  @override
  String get chatStartChat => 'ابدأ محادثة';

  @override
  String relativeMinutesAgo(int minutes) {
    String _temp0 = intl.Intl.pluralLogic(
      minutes,
      locale: localeName,
      other: 'قبل $minutes دقيقة',
      many: 'قبل $minutes دقيقة',
      few: 'قبل $minutes دقائق',
      two: 'قبل دقيقتين',
      one: 'قبل دقيقة واحدة',
      zero: 'الآن',
    );
    return '$_temp0';
  }

  @override
  String relativeHoursAgo(int hours) {
    String _temp0 = intl.Intl.pluralLogic(
      hours,
      locale: localeName,
      other: 'قبل $hours ساعة',
      many: 'قبل $hours ساعة',
      few: 'قبل $hours ساعات',
      two: 'قبل ساعتين',
      one: 'قبل ساعة واحدة',
    );
    return '$_temp0';
  }

  @override
  String get aboutThisTest => 'عن التحليل';

  @override
  String get whatYourResultMayMean => 'ماذا قد تعني نتيجتك';

  @override
  String get mealExample => 'مثال';

  @override
  String get mealPhotoTip => 'صوّر وجبتك من الأعلى للحصول على نتائج أفضل.';

  @override
  String get mealTakePhoto => 'التقاط صورة';

  @override
  String get mealChooseLibrary => 'الاختيار من المعرض';

  @override
  String get mealRecent => 'الوجبات الأخيرة';

  @override
  String get mealNoHistory => 'لا توجد وجبات محللة بعد.';

  @override
  String get mealNoHistoryHint => 'التقط صورة لتحليل وجبتك الأولى.';

  @override
  String get mealHistoryError => 'تعذر تحميل الوجبات الأخيرة.';

  @override
  String get mealChange => 'تغيير';

  @override
  String get mealPhotoReady => 'الصورة جاهزة للتحليل';

  @override
  String get mealNameOptional => 'اسم الوجبة · اختياري';

  @override
  String get mealNameHint => 'مثلاً طبق الغداء';

  @override
  String get mealNotesOptional => 'ملاحظات · اختياري';

  @override
  String get mealNotesHint => 'أي معلومات تود إضافتها عن الوجبة';

  @override
  String get mealAnalyze => 'تحليل الوجبة';

  @override
  String get mealAnalyzing => 'نحلل وجبتك…';

  @override
  String get mealComplete => 'اكتمل التحليل';

  @override
  String get mealFailed => 'فشل التحليل';

  @override
  String get mealFailedHint => 'تعذر تحليل هذه الصورة. يمكنك تجربة صورة جديدة.';

  @override
  String get mealCalories => 'السعرات المقدّرة';

  @override
  String get mealUnavailable => 'غير متاح';

  @override
  String get mealEstimateNote => 'تقدير — قد تختلف القيم الفعلية.';

  @override
  String get mealFoods => 'الأطعمة المكتشفة';

  @override
  String get mealNoFoods => 'لم يتم التعرف على أطعمة.';

  @override
  String get mealFoodNote => 'تحديد الأطعمة تقريبي.';

  @override
  String get mealNutrition => 'نظرة RepoCare الغذائية';

  @override
  String get mealNoSummary => 'لا تتوفر نظرة غذائية.';

  @override
  String get mealDisclaimer => 'المعلومات الغذائية تقديرية وليست نصيحة طبية.';

  @override
  String get mealNew => 'وجبة جديدة';

  @override
  String get mealDone => 'تم';

  @override
  String get mealSavedPhotoUnavailable =>
      'لا تُعرض الصور في التحليلات المحفوظة.';

  @override
  String get mealDelete => 'حذف التحليل';

  @override
  String get mealDeleteQuestion => 'حذف هذا التحليل؟';

  @override
  String get mealDeleteHint => 'سيُحذف هذا التحليل المحفوظ نهائياً.';

  @override
  String get mealDeleteFailed => 'تعذر حذف التحليل. حاول مرة أخرى.';

  @override
  String get mealNotFound =>
      'هذا التحليل غير متاح أو لا تملك صلاحية الوصول إليه.';

  @override
  String get mealImageMissing => 'اختر صورة وجبة أولاً.';

  @override
  String get mealImageEmpty => 'الصورة المحددة فارغة. اختر صورة أخرى.';

  @override
  String get mealImageTooLarge => 'الصورة أكبر من 5 ميغابايت. اختر صورة أصغر.';

  @override
  String get mealImageUnsupported => 'اختر صورة JPEG أو PNG أو WebP.';

  @override
  String get mealImageUnreadable => 'تعذرت قراءة الصورة. اختر صورة أخرى.';

  @override
  String get mealPickerError => 'تعذر فتح الكاميرا أو معرض الصور.';

  @override
  String get mealUploadError => 'تعذر تحليل الوجبة. حاول مرة أخرى.';

  @override
  String get mealUploadUncertain =>
      'انتهى الاتصال قبل تأكيد النتيجة. تحقق من الوجبات الأخيرة قبل إعادة المحاولة.';

  @override
  String get mealLoginRequired => 'سجّل الدخول لعرض تحليلات الوجبات.';

  @override
  String get mealItems => 'عناصر';

  @override
  String get mealAttention => 'انتباه';

  @override
  String get mealNotesTitle => 'ملاحظات الوجبة';

  @override
  String get mealNoteSource => 'المصدر';

  @override
  String get mealCategorySUGARY_DRINK => 'مشروب محلى';

  @override
  String get mealCategorySWEETS_DESSERT => 'حلويات';

  @override
  String get mealCategoryDATES => 'تمر';

  @override
  String get mealCategoryFRIED_FOOD => 'طعام مقلي';

  @override
  String get mealCategoryPROCESSED_MEAT => 'لحوم مصنعة';

  @override
  String get mealCategoryRED_MEAT => 'لحوم حمراء';

  @override
  String get mealCategoryPOULTRY => 'دواجن';

  @override
  String get mealCategoryFISH_SEAFOOD => 'أسماك ومأكولات بحرية';

  @override
  String get mealCategoryEGGS => 'بيض';

  @override
  String get mealCategoryDAIRY => 'ألبان';

  @override
  String get mealCategoryWHITE_RICE_REFINED_GRAINS => 'أرز أبيض وحبوب مكررة';

  @override
  String get mealCategoryWHOLE_GRAINS => 'حبوب كاملة';

  @override
  String get mealCategoryBREAD => 'خبز';

  @override
  String get mealCategoryLEGUMES => 'بقوليات';

  @override
  String get mealCategoryVEGETABLES => 'خضروات';

  @override
  String get mealCategoryFRUIT => 'فواكه';

  @override
  String get mealCategoryNUTS_SEEDS => 'مكسرات وبذور';

  @override
  String get mealCategorySALTY_SNACKS => 'وجبات خفيفة مالحة';

  @override
  String get mealCategoryFAST_FOOD => 'وجبات سريعة';

  @override
  String get mealCategoryUNSWEETENED_DRINK => 'مشروب غير محلى';

  @override
  String get mealCategoryOTHER => 'أخرى';

  @override
  String get mealRateLimited => 'وصلت للحد المسموح للتحليل، جرّب لاحقًا.';

  @override
  String mealRetryMinutes(int minutes) {
    return 'وصلت للحد المسموح للتحليل، جرّب بعد $minutes دقيقة.';
  }

  @override
  String get mealRetryMinute =>
      'وصلت للحد المسموح للتحليل، جرّب بعد دقيقة واحدة.';

  @override
  String get validationNameTooLong => 'يجب ألا يتجاوز الاسم 100 حرف.';

  @override
  String get validationAgeRange => 'أدخل عمرًا بين 1 و120 سنة.';

  @override
  String get validationHeightRange => 'أدخل طولًا بين 50 و250 سم.';

  @override
  String get validationWeightRange => 'أدخل وزنًا بين 2 و400 كجم.';

  @override
  String get validationListLimit => 'لا تضف أكثر من 20 عنصرًا.';

  @override
  String get validationListItem => 'يجب أن يحتوي كل عنصر على 1 إلى 100 حرف.';

  @override
  String get validationListDuplicate => 'هذا العنصر موجود في القائمة بالفعل.';

  @override
  String get validationFailed => 'يرجى تصحيح الحقول المحددة.';

  @override
  String get reportNameTooLong => 'يجب ألا يتجاوز اسم التقرير 100 حرف.';

  @override
  String get reportPdfPageGuidance =>
      'تُعالج ملفات PDF حتى 20 صفحة. قد تفشل الملفات الأطول بعد رفعها.';

  @override
  String get bodyTemperatureDashboard => 'حرارة المعصم';

  @override
  String get scoreOutOf100 => 'من 100';

  @override
  String get designSystemDev => 'نظام التصميم (للمطوّرين)';

  @override
  String get dashboardHeroTitle => 'صحة قلبك';

  @override
  String dashboardHeroFactorCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count عامل',
      many: '$count عاملًا',
      few: '$count عوامل',
      two: 'عاملان',
      one: 'عامل واحد',
      zero: 'لا توجد عوامل',
    );
    return '$_temp0';
  }

  @override
  String dashboardHeroAskLowest(String factor) {
    return '$factor هو الأكثر تأثيرًا على نتيجتك. هل تريد أن تفهم السبب؟';
  }

  @override
  String get dashboardHeroAskGeneral => 'هل تريد أن تفهم نتيجتك الصحية؟';

  @override
  String dashboardHeroQuestionLowest(String factor) {
    return 'اشرح لي لماذا يُعد $factor الأكثر تأثيرًا على نتيجتي الصحية.';
  }

  @override
  String get dashboardHeroQuestionGeneral =>
      'اشرح لي نتيجتي الصحية والعوامل المؤثرة فيها.';

  @override
  String get dashboardAttentionTitle => 'من تقاريرك · يحتاج انتباهك';

  @override
  String get dashboardAttentionAll => 'الكل';

  @override
  String get dashboardWhatDoesItMean => 'ماذا تعني؟';

  @override
  String get dashboardAllInRange => 'جميع نتائج آخر تقرير ضمن النطاق المرجعي';

  @override
  String get dashboardUploadTitle => 'ارفع تقريرًا';

  @override
  String get dashboardUploadSubtitle => 'PDF أو صورة';

  @override
  String get dashboardMealTitle => 'صوّر وجبتك';

  @override
  String get dashboardMealSubtitle => 'حلّل وجبتك بصورة';

  @override
  String dashboardMealLastCalories(String kcal) {
    return 'آخر وجبة ≈ $kcal سعرة';
  }

  @override
  String get reportDonutResults => 'نتائج';

  @override
  String reportResultsSummarySemantics(
    int total,
    int normal,
    int high,
    int low,
  ) {
    return 'عدد النتائج $total: طبيعي $normal، مرتفع $high، منخفض $low';
  }

  @override
  String reportTabOutOfRange(int count) {
    return 'خارج النطاق · $count';
  }

  @override
  String reportTabNormal(int count) {
    return 'طبيعي · $count';
  }

  @override
  String reportTabAll(int count) {
    return 'الكل · $count';
  }

  @override
  String get reportWithinRange => 'ضمن النطاق';

  @override
  String get reportOtherResults => 'نتائج أخرى';

  @override
  String get reportNoOutOfRangeResults => 'لا توجد نتائج خارج النطاق.';

  @override
  String get reportNoNormalResults => 'لا توجد نتائج ضمن النطاق.';

  @override
  String get reportAskAboutReport => 'اسأل عن التقرير';

  @override
  String get reportAskAboutResult => 'اسأل عن هذه النتيجة';

  @override
  String get reportHideExplanation => 'إخفاء الشرح';

  @override
  String get reportWhatDoesItMean => 'ماذا تعني النتيجة؟';

  @override
  String get reportsSubtitle => 'تقاريرك المخبرية في مكان واحد';

  @override
  String get reportsFilterAll => 'الكل';

  @override
  String get reportsNoDate => 'بدون تاريخ';

  @override
  String get trendsExplainer =>
      'تتبّع كيف تتغير نتائج تحاليلك وقراءات سوارك مع كل تقرير وقراءة جديدة';

  @override
  String trendsUpdatedAt(String time) {
    return 'آخر تحديث $time';
  }

  @override
  String trendsTabLab(int count) {
    return 'التحاليل · $count';
  }

  @override
  String trendsTabWearable(int count) {
    return 'السوار · $count';
  }

  @override
  String get trendsBiggestChange => 'أبرز تغيّر';

  @override
  String trendsAskQuestion(String name) {
    return 'ماذا يعني اتجاه $name؟';
  }

  @override
  String get trendsFromWearable => 'من السوار';

  @override
  String get trendsLast7Days => 'آخر 7 أيام';

  @override
  String get trendsFromLab => 'من التحاليل';

  @override
  String trendsMarkerCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count مؤشر',
      many: '$count مؤشرًا',
      few: '$count مؤشرات',
      two: 'مؤشران',
      one: 'مؤشر واحد',
    );
    return '$_temp0';
  }

  @override
  String trendsShowMore(int count) {
    return 'عرض $count أخرى';
  }

  @override
  String get trendsNotEnoughNote =>
      '«قراءات غير كافية» يعني أن القراءات ما زالت قليلة أو تواريخها غير واضحة. كل تقرير جديد ترفعه يوضّح الاتجاه أكثر.';

  @override
  String trendReadingCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count قراءة',
      many: '$count قراءة',
      few: '$count قراءات',
      two: 'قراءتان',
      one: 'قراءة واحدة',
    );
    return '$_temp0';
  }

  @override
  String get trendTwoReadingsNote => 'قراءتان · نحتاج قراءة ثالثة';

  @override
  String get trendRising => 'يرتفع';

  @override
  String get trendFalling => 'ينخفض';

  @override
  String get trendUpAndDown => 'يتغير صعودًا ونزولًا';

  @override
  String get trendUpAndDownShort => 'متقلب';

  @override
  String get trendNotEnoughReadings => 'قراءات غير كافية';

  @override
  String trendChangeFromTo(String first, String last, String period) {
    return 'من $first إلى $last خلال $period';
  }

  @override
  String trendChangeSameDay(String first, String last) {
    return 'من $first إلى $last في اليوم نفسه';
  }

  @override
  String trendOneReading(String value) {
    return 'قراءة واحدة حتى الآن: $value';
  }

  @override
  String trendPeriodDays(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count يوم',
      many: '$count يومًا',
      few: '$count أيام',
      two: 'يومين',
      one: 'يوم',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodWeeks(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count أسبوع',
      many: '$count أسبوعًا',
      few: '$count أسابيع',
      two: 'أسبوعين',
      one: 'أسبوع',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodMonths(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count شهر',
      many: '$count شهرًا',
      few: '$count أشهر',
      two: 'شهرين',
      one: 'شهر',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodYears(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count سنة',
      many: '$count سنة',
      few: '$count سنوات',
      two: 'سنتين',
      one: 'سنة',
    );
    return '$_temp0';
  }

  @override
  String get trendLegendNoFlag => 'بدون تصنيف';

  @override
  String get trendSourceReport => 'من تقرير تحاليل';

  @override
  String get heartScoreHistoryTitle => 'تطور النتيجة';

  @override
  String heartScoreContributes(String points) {
    return 'هذا العامل يساهم بـ $points من 100';
  }

  @override
  String heartScoreUnavailableNeed(String what) {
    return 'غير متاح — نحتاج $what لحسابه';
  }

  @override
  String get heartScoreNeedProfile => 'طولك ووزنك في ملفك الشخصي';

  @override
  String get heartScoreNeedLipidsTest => 'تحليل دهون الدم';

  @override
  String get heartScoreNeedGlucoseTest => 'تحليل سكر الدم';

  @override
  String heartScoreFromReport(String date) {
    return 'من تقرير · $date';
  }

  @override
  String get heartScoreFromReportNoDate => 'من تقرير';

  @override
  String get heartScoreFromProfile => 'من ملفك الشخصي';

  @override
  String heartScoreAttentionResults(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count نتيجة تستدعي الانتباه',
      many: '$count نتيجة تستدعي الانتباه',
      few: '$count نتائج تستدعي الانتباه',
      two: 'نتيجتان تستدعيان الانتباه',
      one: 'نتيجة واحدة تستدعي الانتباه',
    );
    return '$_temp0';
  }

  @override
  String get heartScoreCantCalculate => 'لا يمكن حساب الدرجة بعد';

  @override
  String heartScoreMissing(String missing) {
    return 'ينقصها: $missing';
  }

  @override
  String get heartScoreListSeparator => '، ';

  @override
  String get heartScoreUploadAction => 'ارفع تقريرًا';

  @override
  String get heartScoreCompleteProfileAction => 'إكمال الملف';

  @override
  String alertsUnreadCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count تنبيه غير مقروء',
      many: '$count تنبيهًا غير مقروء',
      few: '$count تنبيهات غير مقروءة',
      two: 'تنبيهان غير مقروءين',
      one: 'تنبيه واحد غير مقروء',
    );
    return '$_temp0';
  }

  @override
  String get alertsEmptyMessage => 'سنخبرك عندما يظهر ما يستحق انتباهك.';

  @override
  String get alertSeverityHigh => 'مهم';

  @override
  String get alertSeverityLow => 'للعلم';

  @override
  String get alertAbnormalTitle => 'نتائج تحتاج انتباهك';

  @override
  String get alertAbnormalMessage => 'بعض نتائج تقريرك خارج النطاق المرجعي.';

  @override
  String get alertReportFailedTitle => 'تعذّرت معالجة التقرير';

  @override
  String get alertReportFailedMessage =>
      'حاول رفع التقرير مرة أخرى بصورة أوضح.';

  @override
  String get alertUnsupportedTitle => 'نوع تقرير غير مدعوم';

  @override
  String get alertUnsupportedMessage =>
      'لم نتعرف على تحاليل مدعومة في هذا التقرير.';

  @override
  String get alertProfileTitle => 'أكمل ملفك الصحي';

  @override
  String get alertProfileMessage =>
      'بعض البيانات تساعدنا على حساب نتيجتك بدقة.';

  @override
  String get alertBatteryTitle => 'بطارية الجهاز منخفضة';

  @override
  String get alertBatteryMessage => 'اشحن جهازك لتستمر القراءات.';

  @override
  String get alertNoReadingsTitle => 'لم تصل قراءات جديدة';

  @override
  String get alertNoReadingsMessage => 'تأكد من اتصال جهازك.';

  @override
  String get alertMealTitle => 'ملاحظة على وجبتك';

  @override
  String get alertMealMessage => 'وجبتك مرتبطة بنتائج في تقاريرك.';

  @override
  String get alertGenericTitle => 'تنبيه جديد';

  @override
  String get alertActionViewMeal => 'عرض الوجبة';

  @override
  String get mealFromGallery => 'من المعرض';

  @override
  String get mealAnalyzingHint => 'قد يستغرق ذلك بضع ثوانٍ.';

  @override
  String get mealUnnamed => 'وجبة';

  @override
  String get mealDetailsTitle => 'تفاصيل الوجبة';

  @override
  String get mealKcal => 'سعرة';

  @override
  String get mealCaloriesUnavailable => 'تعذّر تقدير السعرات';

  @override
  String mealFoodCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count طعام',
      many: '$count طعامًا',
      few: '$count أطعمة',
      two: 'طعامان',
      one: 'طعام واحد',
      zero: 'لا أطعمة',
    );
    return '$_temp0';
  }

  @override
  String get mealLinkedToReports => 'مرتبطة بتقاريرك';

  @override
  String get mealNotRecognized => 'لم يتم التعرف';

  @override
  String get mealLinkedNotesTitle => 'مرتبطة بنتائج تقاريرك';

  @override
  String get mealLinkedExplain => 'لهذا تظهر الوجبة بعلامة «مرتبطة بتقاريرك».';

  @override
  String mealNoteFallback(String biomarker) {
    return 'هذه الوجبة مرتبطة بنتيجة $biomarker في تقريرك.';
  }

  @override
  String mealNoteSourceLine(String source) {
    return 'المصدر: $source';
  }

  @override
  String get mealAskAbout => 'اسأل عن هذه الوجبة';

  @override
  String get mealAskQuestion => 'ما رأيك في هذه الوجبة؟';

  @override
  String get mealTryAgain => 'حاول مرة أخرى';

  @override
  String get deviceDataStress => 'تقدير التوتر';

  @override
  String get bandPhaseDisconnected => 'غير متصل';

  @override
  String get bandPhaseScanning => 'جارٍ البحث عن سوار RepoCare…';

  @override
  String get bandPhaseConnecting => 'جارٍ الاتصال…';

  @override
  String get bandPhaseConnected => 'متصل';

  @override
  String bandPhaseReconnecting(int attempt, int total) {
    return 'جارٍ إعادة الاتصال… ($attempt من $total)';
  }

  @override
  String get bandPhaseSleeping => 'في وضع السكون';

  @override
  String get bandPhaseWaking => 'جارٍ التنشيط…';

  @override
  String get bandPhaseSleepPending => 'جارٍ الانتقال إلى السكون…';

  @override
  String get bandPhaseNoData => 'متصل – لا توجد بيانات';

  @override
  String get bandActionSleep => 'إسكان السوار';

  @override
  String get bandActionWake => 'تنشيط السوار';

  @override
  String get bandActionDisconnect => 'قطع الاتصال';

  @override
  String get bandActionCancel => 'إلغاء';

  @override
  String get bandBatteryUnavailable => 'البطارية غير متاحة';

  @override
  String get bandBatteryCharging => 'قيد الشحن';

  @override
  String get bandLiveReadings => 'القراءات المباشرة';

  @override
  String get bandMetricHeartRate => 'معدل النبض';

  @override
  String get bandMetricSpo2 => 'تقدير SpO₂';

  @override
  String get bandMetricSkinTemp => 'حرارة جلد المعصم';

  @override
  String get bandMetricStress => 'تقدير التوتر';

  @override
  String get bandUnitBpm => 'نبضة/د';

  @override
  String get bandConfidenceHigh => 'ثقة عالية';

  @override
  String get bandConfidenceMedium => 'ثقة متوسطة';

  @override
  String get bandConfidenceLow => 'ثقة منخفضة';

  @override
  String get bandSpo2Note => 'تقدير أولي غير معاير';

  @override
  String get bandTempStabilizing => 'قيد الاستقرار';

  @override
  String get bandTempReady => 'جاهزة';

  @override
  String get bandTempDeviceHeat => 'السوار يسخن';

  @override
  String get bandTempNote => 'حرارة سطح الجلد، وليست حرارة الجسم الداخلية.';

  @override
  String get bandValueUnavailable => 'غير متاح';

  @override
  String get bandReasonNoContact => 'ضع طرف إصبعك برفق على المستشعر';

  @override
  String get bandReasonSettling => 'جارٍ الاستقرار…';

  @override
  String get bandReasonMeasuring => 'جارٍ القياس…';

  @override
  String get bandReasonSensorMissing => 'لم يُكتشف مستشعر النبض';

  @override
  String get bandReasonMotion => 'حافظ على الثبات';

  @override
  String get bandStressLow => 'منخفض';

  @override
  String get bandStressModerate => 'متوسط';

  @override
  String get bandStressHigh => 'مرتفع';

  @override
  String bandStressScore(int score) {
    return '$score / 100';
  }

  @override
  String get bandStressBaselineNote => 'مقارنةً بخط الأساس الشخصي لك';

  @override
  String get bandStressDisclaimer => 'تقدير فسيولوجي تجريبي، وليس تشخيصًا.';

  @override
  String bandStressLastResult(String level, String score) {
    return 'آخر نتيجة: $level ($score)';
  }

  @override
  String get bandStressMsgSensorMissing => 'لم يُكتشف مستشعر النبض';

  @override
  String get bandStressMsgMovement => 'تم رصد حركة – حافظ على الثبات';

  @override
  String get bandStressMsgNotCalibrated =>
      'لم تتم المعايرة بعد – ضع طرف إصبعك على المستشعر واجلس بثبات لمدة دقيقتين';

  @override
  String get bandStressMsgPlaceFinger =>
      'ضع طرف إصبعك على المستشعر وحافظ على الثبات لفحص مدته 60 ثانية';

  @override
  String bandStressMsgCalibrating(int seconds) {
    return 'جارٍ المعايرة – اجلس بثبات، متبقٍ $seconds ث';
  }

  @override
  String get bandStressMsgWaitingHr => 'جارٍ المعايرة – بانتظار نبض صالح';

  @override
  String get bandStressMsgWaitingWindow =>
      'جارٍ المعايرة – بانتظار دقيقتين من إشارة نظيفة';

  @override
  String bandStressMsgCalibrationSaved(int seconds) {
    return 'تم حفظ خط الأساس – حافظ على الثبات $seconds ث إضافية';
  }

  @override
  String bandStressMsgMeasuring(int seconds) {
    return 'جارٍ القياس – حافظ على الثبات، متبقٍ $seconds ث';
  }

  @override
  String get bandStressMsgWaitingBeats => 'بانتظار نبضات نظيفة';

  @override
  String get bandStressMsgStable => 'نتيجة مستقرة';

  @override
  String get bandStressMsgPreliminary =>
      'نتيجة أولية – حافظ على الثبات للحصول على نتيجة مستقرة';

  @override
  String get bandStressMsgSleeping => 'السوار في وضع السكون';

  @override
  String get bandStressMsgDisconnected => 'السوار غير متصل';

  @override
  String get bandSignalGood => 'إشارة جيدة';

  @override
  String get bandSignalFair => 'إشارة مقبولة';

  @override
  String get bandSignalWeak => 'إشارة ضعيفة';

  @override
  String get bandSignalNone => 'لا توجد إشارة';

  @override
  String get bandStill => 'ثابت';

  @override
  String get bandMoving => 'متحرك';

  @override
  String get bandUpdatedNow => 'تم التحديث الآن';

  @override
  String bandUpdatedAgo(int seconds) {
    return 'آخر تحديث قبل $seconds ث';
  }

  @override
  String get bandFingertipHint =>
      'المس المستشعر بطرف إصبعك بلطف وثبات، ولا تضغط عليه بقوة.';

  @override
  String get bandSleepingHint =>
      'السوار في وضع الاستعداد. القياسات متوقفة ويبقى البلوتوث متصلاً.';

  @override
  String get bandWakingHint =>
      'جارٍ إعادة تشغيل المستشعرات. ستستقر القراءات قبل ظهورها.';

  @override
  String bandSessionProgress(int seconds) {
    return 'جلسة القياس $seconds ث';
  }

  @override
  String bandSavedReadings(int count) {
    return 'تم حفظ $count قراءة في RepoCare';
  }

  @override
  String get bandSavingFailed =>
      'تعذر حفظ بعض القراءات، ولن تُعاد محاولة حفظها.';

  @override
  String get bandRegistering => 'جارٍ ربط السوار بحسابك…';

  @override
  String get bandRegistrationFailed =>
      'تعذر ربط السوار بحسابك. لا تُحفظ القراءات بعد.';

  @override
  String get bandDemoNotice =>
      'سوار تجريبي (محاكي). القيم مُحاكاة ولا تُحفظ أبدًا.';

  @override
  String get bandDemoSimulateLoss => 'محاكاة فقدان الإشارة';

  @override
  String get bandDemoSimulatedTag => 'مُحاكاة';

  @override
  String get bandIssueBluetoothUnsupported =>
      'البلوتوث غير متاح على هذا الجهاز.';

  @override
  String get bandIssueBluetoothOff => 'البلوتوث مغلق. شغّله ثم حاول مجددًا.';

  @override
  String get bandIssuePermissionDenied =>
      'تم رفض إذن البلوتوث. اسمح بـ«الأجهزة المجاورة» لتطبيق RepoCare من الإعدادات ثم حاول مجددًا.';

  @override
  String get bandIssueLocationOff =>
      'شغّل خدمات الموقع للبحث عن السوار (مطلوب في هذا الإصدار من أندرويد).';

  @override
  String get bandIssueDeviceNotFound =>
      'لم يُعثر على سوار RepoCare. تأكد من شحنه وقربه منك.';

  @override
  String get bandIssueConnectionFailed => 'تعذر الاتصال بالسوار. حاول مجددًا.';

  @override
  String get bandIssueConnectionLost => 'انقطع الاتصال بالسوار.';

  @override
  String get bandIssueProtocolUnsupported =>
      'يرسل هذا السوار بيانات بتنسيق غير مدعوم. حدّث برنامج السوار أو التطبيق.';

  @override
  String get bandIssueMissingCharacteristics =>
      'لا يوفر هذا الجهاز خدمة سوار RepoCare.';

  @override
  String get bandIssueCommandFailed => 'تعذر إرسال الأمر. حاول مجددًا.';

  @override
  String get bandIssueCommandNotConfirmed =>
      'لم يؤكد السوار الأمر. تحقق من الاتصال وحاول مجددًا.';

  @override
  String get bandIssueCommandRejected => 'لم يقبل السوار الأمر.';

  @override
  String get bandIssueWakeNoData => 'تنشّط السوار لكنه لم يرسل قياسات بعد.';

  @override
  String get bandTechnicalDetails => 'التفاصيل التقنية';

  @override
  String get bandTechPpgState => 'حالة PPG';

  @override
  String get bandTechSignalQuality => 'جودة الإشارة';

  @override
  String get bandTechHrConfidence => 'ثقة النبض';

  @override
  String get bandTechRhythm => 'فحص الإيقاع (الارتباط الذاتي)';

  @override
  String get bandTechPrv => 'PRV (RMSSD)';

  @override
  String get bandTechPrvWindow => 'نافذة PRV';

  @override
  String get bandTechCoverage => 'تغطية النبضات';

  @override
  String get bandTechRejected => 'النبضات المرفوضة';

  @override
  String get bandTechSession => 'مدة الجلسة';

  @override
  String get bandTechSpo2Ratio => 'نسبة SpO₂ (R)';

  @override
  String get bandTechPerfusion => 'مؤشر التروية';

  @override
  String get bandTechMotion => 'حركة RMS';

  @override
  String get bandTechTempState => 'حالة الحرارة';

  @override
  String get bandTechBatteryVoltage => 'جهد البطارية';

  @override
  String get bandTechUptime => 'مدة التشغيل';

  @override
  String get bandTechBootId => 'معرّف الإقلاع';

  @override
  String get bandTechSequence => 'تسلسل الحزم';

  @override
  String get bandTechMissed => 'الحزم المفقودة';

  @override
  String get bandTechPacketVersion => 'إصدار الحزمة';

  @override
  String get bandTechBaseline => 'خط أساس التوتر';

  @override
  String get bandTechBaselineNone => 'غير معاير';

  @override
  String get bandTechBaselineNotSaved => 'محفوظ لهذا الاتصال فقط (تعذر الحفظ)';

  @override
  String get bandRecalibrate => 'إعادة معايرة خط أساس التوتر';

  @override
  String get glucoseTrendRisingFast => 'يرتفع بسرعة';

  @override
  String get glucoseTrendRising => 'يرتفع';

  @override
  String get glucoseTrendRisingSlowly => 'يرتفع ببطء';

  @override
  String get glucoseTrendSteady => 'مستقر';

  @override
  String get glucoseTrendFallingSlowly => 'ينخفض ببطء';

  @override
  String get glucoseTrendFalling => 'ينخفض';

  @override
  String get glucoseTrendFallingFast => 'ينخفض بسرعة';

  @override
  String glucoseChartSemantics(int count, String from, String to) {
    return 'مخطط الجلوكوز يضم $count قراءة من $from إلى $to.';
  }

  @override
  String glucoseChartPointSemantics(String value, String time) {
    return '$value عند $time';
  }

  @override
  String glucoseValueMgDl(String value) {
    return '$value ملغ/دسل';
  }

  @override
  String get glucoseInsightsTitle => 'السكر';

  @override
  String get glucoseInsightsSubtitle => 'Nightscout';

  @override
  String get glucoseInsightsDescription =>
      'اعرض قراءات الجلوكوز من موقع Nightscout الخاص بك.';

  @override
  String get glucoseInsightsDataNote =>
      'يقرأ RepoCare قراءات الجلوكوز من موقع Nightscout الخاص بك فقط، ولا يغيّر فيه أي شيء.';

  @override
  String get glucoseInsightsSafetyNotice =>
      'قراءات الجلوكوز لأغراض معلوماتية فقط. لا تعتمد عليها في تحديد جرعات الإنسولين أو العلاج.';

  @override
  String get glucoseInsightsNotAvailable => 'ميزة السكر غير متاحة حاليًا.';

  @override
  String get nightscoutConnectTitle => 'اربط موقع Nightscout الخاص بك';

  @override
  String get nightscoutSiteUrlLabel => 'رابط Nightscout';

  @override
  String get nightscoutAccessKeyLabel => 'مفتاح الوصول';

  @override
  String get nightscoutShowAccessKey => 'إظهار مفتاح الوصول';

  @override
  String get nightscoutHideAccessKey => 'إخفاء مفتاح الوصول';

  @override
  String get nightscoutAccessKeyNote =>
      'استخدم مفتاح وصول للقراءة فقط (الدور \"readable\").';

  @override
  String get nightscoutConnect => 'ربط';

  @override
  String get nightscoutReconnect => 'إعادة الربط';

  @override
  String get nightscoutSetupGuideLink => 'كيف أُعِدّ Nightscout؟';

  @override
  String get nightscoutSiteUrlRequired => 'أدخل رابط Nightscout.';

  @override
  String get nightscoutAccessKeyRequired => 'أدخل مفتاح الوصول.';

  @override
  String get nightscoutErrorInvalidSiteUrl =>
      'أدخل عنوان HTTPS لموقع Nightscout فقط، دون مسار أو منفذ أو أجزاء إضافية.';

  @override
  String get nightscoutErrorSiteNotAllowed =>
      'حاليًا، ندعم مواقع Nightscout Pro فقط (HTTPS).';

  @override
  String get nightscoutErrorInvalidAccessKey =>
      'لا يبدو هذا مفتاح وصول من Nightscout. انسخ الرمز من Admin Tools، وليس الـ API secret.';

  @override
  String get nightscoutErrorAccessKeyRejected =>
      'لم يقبل Nightscout مفتاح الوصول هذا. ربما يكون خاطئًا أو أُلغي أو انتهت صلاحيته.';

  @override
  String get nightscoutErrorAccessKeyNotReadOnly =>
      'هذا المفتاح يستطيع تعديل البيانات. أنشئ مفتاحًا بالدور \"readable\" فقط.';

  @override
  String get nightscoutErrorPermissionMissing =>
      'هذا المفتاح لا يستطيع قراءة قراءات الجلوكوز أو العلاجات. تحقّق من دوره في Admin Tools.';

  @override
  String get nightscoutErrorUnsupportedServer =>
      'هذا الموقع لا يوفّر إصدار واجهة Nightscout الذي يحتاجه RepoCare (API v3).';

  @override
  String get nightscoutErrorRateLimited =>
      'طلب Nightscout من RepoCare التمهّل. يرجى المحاولة مرة أخرى بعد بضع دقائق.';

  @override
  String get nightscoutErrorUpstreamUnavailable =>
      'تعذّر الوصول إلى موقع Nightscout الخاص بك. يرجى المحاولة لاحقًا.';

  @override
  String get nightscoutErrorTemporarilyUnavailable =>
      'ميزة السكر غير متاحة مؤقتًا. يرجى المحاولة لاحقًا.';

  @override
  String get nightscoutErrorValidation =>
      'تحقّق من رابط الموقع ومفتاح الوصول، ثم حاول مرة أخرى.';

  @override
  String get nightscoutErrorNetwork =>
      'تعذّر الوصول إلى RepoCare. تحقّق من اتصالك وحاول مرة أخرى.';

  @override
  String get nightscoutErrorSessionExpired =>
      'انتهت جلستك. يرجى تسجيل الدخول مرة أخرى.';

  @override
  String get nightscoutErrorNotConnected => 'Nightscout غير مربوط.';

  @override
  String get nightscoutErrorAuthFailed =>
      'لم يعد Nightscout يقبل مفتاح الوصول الخاص بك. أعد الربط بمفتاح جديد.';

  @override
  String get nightscoutErrorSyncInProgress =>
      'هناك مزامنة قيد التشغيل بالفعل. حاول مرة أخرى بعد قليل.';

  @override
  String get nightscoutErrorSyncInterrupted =>
      'توقفت المزامنة قبل أن تكتمل. البيانات المحفوظة باقية، وستُستكمل في المزامنة التالية.';

  @override
  String get nightscoutErrorUnexpected => 'حدث خطأ ما. يرجى المحاولة مرة أخرى.';

  @override
  String nightscoutSyncThrottled(int seconds) {
    return 'يرجى الانتظار $seconds ثانية قبل المزامنة مرة أخرى.';
  }

  @override
  String get nightscoutSyncThrottledShort =>
      'يرجى الانتظار دقيقة قبل المزامنة مرة أخرى.';

  @override
  String get nightscoutSyncDone => 'اكتملت المزامنة.';

  @override
  String get nightscoutSyncNoNewData => 'لا توجد بيانات جديدة منذ آخر مزامنة.';

  @override
  String get nightscoutSyncPartial =>
      'تمت مزامنة جزء من البيانات. زامن مرة أخرى للمتابعة.';

  @override
  String get nightscoutSyncFailed => 'لم تكتمل المزامنة. يرجى المحاولة لاحقًا.';

  @override
  String get nightscoutConnectedNotice =>
      'تم ربط Nightscout. قد تستغرق المزامنة الأولى بضع دقائق.';

  @override
  String get nightscoutDisconnectedNotice =>
      'تم فصل Nightscout. القراءات المخزّنة تبقى في RepoCare.';

  @override
  String get nightscoutDisconnectFailed =>
      'تعذّر الفصل. يرجى المحاولة مرة أخرى.';

  @override
  String get nightscoutSiteTitle => 'موقع Nightscout';

  @override
  String nightscoutConnectedSince(String date) {
    return 'متصل منذ $date';
  }

  @override
  String get nightscoutStateConnected => 'متصل، بانتظار أول مزامنة';

  @override
  String get nightscoutStateSyncing => 'جارٍ المزامنة…';

  @override
  String get nightscoutStateSynced => 'تمت المزامنة';

  @override
  String get nightscoutStateNoData =>
      'متصل، لكن لا توجد قراءات جلوكوز في هذا الموقع';

  @override
  String get nightscoutStateStale => 'متصل، لكن أحدث قراءة ليست حالية';

  @override
  String get nightscoutStateAuthFailed => 'لم يعد مفتاح الوصول مقبولًا';

  @override
  String get nightscoutStateUpstreamError =>
      'فشلت آخر مزامنة مؤقتًا، وستُعاد المحاولة تلقائيًا';

  @override
  String get nightscoutStateUnknown => 'الحالة غير معروفة';

  @override
  String get nightscoutAuthFailedNotice =>
      'لم يعد Nightscout يقبل مفتاح الوصول. قراءاتك المخزّنة محفوظة. أدخل مفتاحًا جديدًا للقراءة فقط لإعادة الربط.';

  @override
  String get nightscoutDisconnect => 'فصل';

  @override
  String get nightscoutDisconnectTitle => 'فصل Nightscout؟';

  @override
  String get nightscoutDisconnectMessage =>
      'سيحذف RepoCare مفتاح الوصول ويوقف المزامنة. قراءات الجلوكوز المخزّنة تبقى في RepoCare.';

  @override
  String get nightscoutLatestReadingTitle => 'أحدث قراءة';

  @override
  String get nightscoutNoReadingYet => 'لم تصل أي قراءة جلوكوز بعد.';

  @override
  String get nightscoutNoDataMessage =>
      'لا توجد قراءات جلوكوز في موقع Nightscout الخاص بك بعد. تأكّد من أن جهاز الرفع يرسل البيانات إلى Nightscout.';

  @override
  String nightscoutMeasuredAt(String time) {
    return 'وقت القياس $time';
  }

  @override
  String get nightscoutReadingCurrent => 'حالية';

  @override
  String get nightscoutReadingNotCurrent => 'ليست حالية';

  @override
  String get nightscoutReadingNotCurrentHint =>
      'مرّ على هذه القراءة أكثر من 15 دقيقة، ولا تعبّر عن مستوى الجلوكوز الآن.';

  @override
  String nightscoutAgeMinutes(int minutes) {
    String _temp0 = intl.Intl.pluralLogic(
      minutes,
      locale: localeName,
      other: 'قبل $minutes دقيقة',
      many: 'قبل $minutes دقيقة',
      few: 'قبل $minutes دقائق',
      two: 'قبل دقيقتين',
      one: 'قبل دقيقة واحدة',
      zero: 'قبل أقل من دقيقة',
    );
    return '$_temp0';
  }

  @override
  String nightscoutAgeHours(int hours) {
    String _temp0 = intl.Intl.pluralLogic(
      hours,
      locale: localeName,
      other: 'قبل $hours ساعة',
      many: 'قبل $hours ساعة',
      few: 'قبل $hours ساعات',
      two: 'قبل ساعتين',
      one: 'قبل ساعة واحدة',
    );
    return '$_temp0';
  }

  @override
  String nightscoutAgeDays(int days) {
    String _temp0 = intl.Intl.pluralLogic(
      days,
      locale: localeName,
      other: 'قبل $days يوم',
      many: 'قبل $days يومًا',
      few: 'قبل $days أيام',
      two: 'قبل يومين',
      one: 'قبل يوم واحد',
    );
    return '$_temp0';
  }

  @override
  String get nightscoutSyncTitle => 'المزامنة';

  @override
  String nightscoutLastSuccessfulSync(String dateTime) {
    return 'آخر مزامنة ناجحة $dateTime';
  }

  @override
  String get nightscoutNeverSynced => 'لم تتم المزامنة بعد';

  @override
  String get nightscoutAutomaticSync =>
      'يزامن RepoCare البيانات تلقائيًا في الخلفية أيضًا.';

  @override
  String get nightscoutSyncNow => 'زامن الآن';

  @override
  String get nightscoutHistoryTitle => 'سجل الجلوكوز';

  @override
  String nightscoutPeriodHours(int hours) {
    return '$hours س';
  }

  @override
  String get nightscoutHistoryEmpty => 'لا توجد قراءات في هذه الفترة.';

  @override
  String get nightscoutHistoryFailed => 'تعذّر تحميل سجل الجلوكوز.';

  @override
  String get nightscoutProvenanceNote =>
      'تأتي القراءات من موقع Nightscout الخاص بك وتُعرض كما خُزّنت، بوحدة ملغ/دسل.';

  @override
  String get nightscoutGuideTitle => 'إعداد Nightscout';

  @override
  String get nightscoutGuideIntro =>
      'اتبع الجزء الذي يناسب إعدادك. ستحتاج إلى عنوان موقع Nightscout ومفتاح وصول للقراءة فقط.';

  @override
  String get nightscoutGuideCredentialsNotice =>
      'لا يطلب RepoCare أبدًا بيانات دخول Medtronic أو Dexcom أو الـ API secret الخاص بـ Nightscout.';

  @override
  String get nightscoutGuideGeneralTitle => 'الإعداد العام عبر Nightscout Pro';

  @override
  String get nightscoutGuideGeneralStep1 =>
      'استضافة Nightscout Pro اشتراك مدفوع. راجع الخطة وسعرها عند الدفع قبل الاشتراك.';

  @override
  String get nightscoutGuideGeneralStep2 =>
      'عندما يصبح موقعك جاهزًا، افتح رابط الموقع الذي حصلت عليه وانسخ العنوان كاملًا كما يظهر تمامًا. قد يتضمن جزءًا خاصًا بالمنطقة، فلا تُعِد كتابته اعتمادًا على مثال.';

  @override
  String get nightscoutGuideGeneralStep3 =>
      'أنشئ مفتاح وصول مخصصًا: سجّل الدخول إلى موقعك باستخدام الـ API secret، وافتح القائمة (الأشرطة الثلاثة أعلى اليمين) واختر Admin Tools.';

  @override
  String get nightscoutGuideGeneralStep4 =>
      'اختر Add New Subject، وامنحه اسمًا، وحدّد الدور \"readable\" فقط، ثم احفظ.';

  @override
  String get nightscoutGuideGeneralStep5 =>
      'انسخ سلسلة الرمز (token) التي تظهر للعنصر الجديد.';

  @override
  String get nightscoutGuideGeneralStep6 =>
      'في RepoCare، أدخل رابط موقعك وذلك الرمز.';

  @override
  String get nightscoutGuideGeneralNote =>
      'لم يتحقق RepoCare بعد من شاشة Admin Tools في المواقع المستضافة لدى Nightscout Pro. هذه الخطوات مأخوذة من وثائق Nightscout.';

  @override
  String get nightscoutGuideMedtronicTitle => 'Medtronic';

  @override
  String get nightscoutGuideMedtronicStep1 =>
      'تصل بيانات Medtronic إلى Nightscout Pro من CareLink عبر Pro Connect.';

  @override
  String get nightscoutGuideMedtronicStep2 =>
      'تعمل إعدادات Medtronic المؤهلة فقط، ويعتمد ذلك على المضخة والمستشعر وتطبيق الهاتف والبلد، لذا تحقّق قبل شراء أي جهاز.';

  @override
  String get nightscoutGuideMedtronicStep3 =>
      'استخدم حساب Medtronic Care Partner (متابِع) منفصلًا ومرتبطًا بحساب CareLink الذي يستقبل البيانات، وليس حساب CareLink الرئيسي.';

  @override
  String get nightscoutGuideMedtronicStep4 =>
      'في حساب Nightscout Pro، افتح Site Settings ثم PRO CONNECT، واضبط المصدر على \"Medtronic CareLink\"، وتأكّد من صحة المنطقة الزمنية.';

  @override
  String get nightscoutGuideMedtronicStep5 =>
      'اختر \"Authenticate CareLink\"، وسجّل الدخول في صفحة Medtronic الرسمية بحساب المتابِع، ثم احفظ.';

  @override
  String get nightscoutGuideMedtronicStep6 =>
      'التأخير بين 5 و20 دقيقة تقريبًا أمر معتاد.';

  @override
  String get nightscoutGuideMedtronicStep7 =>
      'للتأكد من أن الربط يعمل، قارن قيمة قراءة جديدة ووقتها في CareLink وفي Nightscout. تحميل الصفحة وحده ليس دليلًا.';

  @override
  String get nightscoutGuideMedtronicNote =>
      'تُدخل بيانات دخول Medtronic هذه في Nightscout Pro فقط، ولا تُدخل أبدًا في RepoCare.';

  @override
  String get nightscoutGuideDexcomTitle => 'Dexcom';

  @override
  String get nightscoutGuideDexcomStep1 =>
      'توثّق Nightscout Pro استخدام Dexcom Share عبر Pro Connect (المصدر \"Dexcom Share\")، باستخدام حساب Dexcom Share الخاص بك من جهة Nightscout Pro.';

  @override
  String get nightscoutGuideDexcomStep2 =>
      'يعتمد التوفّر على طراز المستشعر والبلد.';

  @override
  String get nightscoutGuideDexcomStep3 =>
      'ينقل Share قراءات الجلوكوز فقط، دون العلاجات أو الكربوهيدرات.';

  @override
  String get nightscoutGuideDexcomStep4 =>
      'لا تشغّل جهاز رفع جلوكوز ثانيًا في الوقت نفسه.';

  @override
  String get nightscoutGuideDexcomNote =>
      'هذه الطريقة موثّقة لدى Nightscout Pro لكن لم يختبرها RepoCare.';

  @override
  String get nightscoutGuideExistingTitle => 'لديك Nightscout بالفعل؟';

  @override
  String get nightscoutGuideExistingStep1 => 'انسخ رابط موقعك كما يظهر تمامًا.';

  @override
  String get nightscoutGuideExistingStep2 =>
      'أنشئ مفتاح وصول للقراءة فقط من Admin Tools بالدور \"readable\".';

  @override
  String get nightscoutGuideLinkAccountSetup => 'Nightscout Pro: إعداد الحساب';

  @override
  String get nightscoutGuideLinkMedtronic => 'Nightscout Pro: Medtronic';

  @override
  String get nightscoutGuideLinkDexcom => 'Nightscout Pro: Dexcom';

  @override
  String get nightscoutGuideLinkAdminTools => 'وثائق Nightscout: Admin Tools';

  @override
  String get nightscoutGuideLinkFailed => 'تعذّر فتح الرابط.';

  @override
  String get glucoseHistoryTitle => 'سجل الجلوكوز';

  @override
  String glucoseHistoryWindow(String from, String to) {
    return 'المعروض: من $from إلى $to';
  }

  @override
  String get glucoseHistoryEarlier => 'أقدم';

  @override
  String get glucoseHistoryLater => 'أحدث';

  @override
  String get glucoseHistoryEmpty => 'لا توجد قراءات جلوكوز في هذه الفترة.';

  @override
  String get glucoseHistoryFailed =>
      'تعذّر تحميل سجل الجلوكوز. اسحب للأسفل للمحاولة مرة أخرى.';

  @override
  String glucoseHistorySources(String sources) {
    return 'مصدر البيانات: $sources';
  }

  @override
  String get glucoseSourceNightscout => 'Nightscout';

  @override
  String get glucoseSourceCareLinkImport => 'استيراد CareLink CSV';

  @override
  String glucoseHistoryMeterNote(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count قراءات من جهاز وخز الإصبع في هذه الفترة ليست جزءًا من خط المستشعر.',
      one:
          'قراءة واحدة من جهاز وخز الإصبع في هذه الفترة ليست جزءًا من خط المستشعر.',
    );
    return '$_temp0';
  }

  @override
  String glucoseHistoryUncertainNote(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count قيم تختلف بين مصادرك في الوقت نفسه ولا تُحتسب.',
      one: 'قيمة واحدة تختلف بين مصادرك في الوقت نفسه ولا تُحتسب.',
    );
    return '$_temp0';
  }

  @override
  String get glucoseHistoryImportedNote =>
      'البيانات المستوردة نسخة من ملف التصدير. ليست مباشرة ولا تتغير إلا عند استيراد ملف جديد.';

  @override
  String get glucoseSourcesTitle => 'مصادر بيانات الجلوكوز لديك';

  @override
  String glucoseSourceLastImport(String date) {
    return 'آخر استيراد: $date';
  }

  @override
  String glucoseSourceLastSync(String date) {
    return 'آخر مزامنة ناجحة: $date';
  }

  @override
  String glucoseSourceCoverage(String from, String to) {
    return 'القراءات من $from إلى $to';
  }

  @override
  String glucoseSourceTimeZone(String zone) {
    return 'المنطقة الزمنية: $zone';
  }

  @override
  String get glucoseSourceImportedNotLive => 'مستورد · غير مباشر';

  @override
  String get glucoseSourcesFailed => 'تعذّر تحميل مصادر البيانات.';

  @override
  String get glucoseInsightsChooseSource =>
      'أضف بيانات الجلوكوز بإحدى طريقتين.';

  @override
  String get careLinkImportOptionTitle => 'استيراد ملف CareLink CSV';

  @override
  String get careLinkImportOptionBody =>
      'ليس لديك حساب Nightscout؟ صدّر بياناتك من Medtronic CareLink كملف CSV واستوردها هنا.';

  @override
  String get careLinkImportAction => 'استيراد CareLink CSV';

  @override
  String get careLinkExportGuideLink => 'كيف تصدّر بيانات الجلوكوز؟';

  @override
  String get nightscoutOptionTitle => 'ربط Nightscout';

  @override
  String get careLinkImportTitle => 'استيراد CareLink CSV';

  @override
  String get careLinkImportIntro =>
      'اختر ملف CSV الذي صدّرته من CareLink Personal. يقرأ RepoCare قراءات المستشعر وقراءات جهاز القياس وإدخالات الكربوهيدرات والجرعات المُعطاة.';

  @override
  String get careLinkPrivacyNote =>
      'يُقرأ الملف على خادم RepoCare ثم يُتجاهل ولا يُحفظ. لا يُرسل اسم ملفك.';

  @override
  String get careLinkChooseFile => 'اختر ملف CSV';

  @override
  String get careLinkChangeFile => 'اختر ملفًا آخر';

  @override
  String careLinkSelectedFile(String name) {
    return 'الملف المختار: $name';
  }

  @override
  String get careLinkTimeZoneTitle => 'المنطقة الزمنية للملف';

  @override
  String get careLinkTimeZoneHelp =>
      'يعرض CareLink الأوقات كما ظهرت على مضختك. اختر المنطقة الزمنية التي كانت ساعة المضخة مضبوطة عليها.';

  @override
  String get careLinkTimeZoneHint => 'اختر منطقة زمنية';

  @override
  String get careLinkTimeZoneConfirm =>
      'كانت ساعة مضختي مضبوطة على هذه المنطقة الزمنية طوال فترة التصدير.';

  @override
  String get careLinkImportSubmit => 'استيراد';

  @override
  String careLinkUploading(int percent) {
    return 'جارٍ الرفع… $percent٪';
  }

  @override
  String get careLinkProcessing =>
      'جارٍ قراءة بياناتك وحفظها… قد يستغرق ذلك دقيقة.';

  @override
  String get careLinkSummaryTitle => 'ملخص الاستيراد';

  @override
  String get careLinkResultSucceeded => 'اكتمل الاستيراد.';

  @override
  String get careLinkResultAlreadyImported =>
      'تم استيراد هذا الملف من قبل. لم تُضف بيانات جديدة.';

  @override
  String get careLinkResultPartial =>
      'تعذّر حفظ الاستيراد بالكامل. حاول مرة أخرى؛ لن يُحتسب أي شيء مرتين.';

  @override
  String get careLinkRetry => 'حاول مرة أخرى';

  @override
  String careLinkCountAccepted(int count) {
    return 'سجلات جديدة: $count';
  }

  @override
  String careLinkCountUpdated(int count) {
    return 'سجلات محدّثة: $count';
  }

  @override
  String careLinkCountDuplicate(int count) {
    return 'مستوردة سابقًا: $count';
  }

  @override
  String careLinkCountUnsupported(int count) {
    return 'صفوف لم تُستورد (القاعدية والتنبيهات والإجماليات اليومية وما شابه): $count';
  }

  @override
  String careLinkCountUncertain(int count) {
    return 'مُستبعدة لعدم التأكد: $count';
  }

  @override
  String careLinkCountRejected(int count) {
    return 'مرفوضة: $count';
  }

  @override
  String careLinkCountFailed(int count) {
    return 'لم تُحفظ: $count';
  }

  @override
  String careLinkObservedSpan(String from, String to) {
    return 'قراءات المستشعر من $from إلى $to';
  }

  @override
  String careLinkUsedTimeZone(String zone) {
    return 'المنطقة الزمنية المستخدمة: $zone';
  }

  @override
  String get careLinkInsulinIncomplete =>
      'إجماليات الإنسولين غير مكتملة: يعرض الملف الإنسولين القاعدي والتلقائي كإجماليات يومية فقط، ولا تُستورد.';

  @override
  String get careLinkViewInsights => 'عرض السكر';

  @override
  String get careLinkTimeZoneMismatchTitle => 'منطقة زمنية مختلفة';

  @override
  String careLinkTimeZoneMismatchMessage(String previous, String selected) {
    return 'استخدمت عمليات الاستيراد السابقة من هذه المضخة المنطقة $previous. هل تريد استيراد هذا الملف بالمنطقة $selected؟ ستُقرأ أوقاته وفق $selected.';
  }

  @override
  String get careLinkTimeZoneMismatchConfirm => 'استيراد على أي حال';

  @override
  String get careLinkErrorNotAvailable => 'استيراد CSV غير متاح بعد.';

  @override
  String get careLinkErrorNetwork =>
      'لا يوجد اتصال بـ RepoCare. تحقّق من الإنترنت وحاول مرة أخرى.';

  @override
  String get careLinkErrorSession =>
      'انتهت جلستك. يُرجى تسجيل الدخول مرة أخرى.';

  @override
  String get careLinkErrorUnsupportedFile =>
      'اختر ملف CareLink بصيغة CSV. لا يمكن استيراد الملفات المضغوطة أو جداول البيانات أو ملفات PDF.';

  @override
  String get careLinkErrorTooLarge =>
      'حجم الملف أكبر من 5 ميغابايت. صدّر فترة أقصر.';

  @override
  String get careLinkErrorEmpty => 'هذا الملف فارغ.';

  @override
  String get careLinkErrorEncoding => 'هذا الملف ليس ملف CSV نصيًا.';

  @override
  String get careLinkErrorNotCareLink =>
      'لا يبدو هذا الملف ملف تصدير CSV من CareLink Personal.';

  @override
  String get careLinkErrorUnit =>
      'يستخدم هذا الملف وحدة mmol/L. لا يمكن حاليًا استيراد إلا الملفات بوحدة mg/dL.';

  @override
  String get careLinkErrorDateFormat => 'تعذّرت قراءة التواريخ في هذا الملف.';

  @override
  String get careLinkErrorClockChanged =>
      'تم تغيير ساعة مضختك خلال هذه الفترة، لذا لا يمكن تحويل أوقاتها بدقة. صدّر فترة لم تتغير فيها الساعة.';

  @override
  String get careLinkErrorTooLong =>
      'يغطي هذا الملف فترة طويلة جدًا. صدّر 90 يومًا كحد أقصى.';

  @override
  String get careLinkErrorNoData =>
      'لا يحتوي هذا الملف على قراءات جلوكوز أو إدخالات كربوهيدرات أو جرعات مُعطاة.';

  @override
  String get careLinkErrorTimeZone => 'اختر منطقة زمنية صحيحة.';

  @override
  String get careLinkErrorInProgress =>
      'هناك استيراد آخر قيد التنفيذ. انتظر قليلًا ثم حاول مرة أخرى.';

  @override
  String get careLinkErrorUnexpected => 'حدث خطأ ما. يُرجى المحاولة مرة أخرى.';

  @override
  String get careLinkGuideTitle => 'تصدير بيانات CareLink';

  @override
  String get careLinkGuideIntro =>
      'يمكن لـ Medtronic CareLink Personal تصدير بيانات المضخة والمستشعر كملف CSV. لا يطلب RepoCare كلمة مرور CareLink أبدًا.';

  @override
  String careLinkGuideStepLabel(int number) {
    return 'الخطوة $number';
  }

  @override
  String get careLinkGuideStep1 =>
      'افتح CareLink Personal وسجّل الدخول بحساب Medtronic الخاص بك.';

  @override
  String get careLinkGuideStep2 => 'افتح التقارير (Reports).';

  @override
  String get careLinkGuideStep3 =>
      'اختر التواريخ التي تريدها (مثل آخر 30 يومًا) ثم اختر Data Export (CSV).';

  @override
  String get careLinkGuideStep4 =>
      'احفظ ملف CSV، ثم عُد إلى RepoCare واختر استيراد CareLink CSV.';

  @override
  String get careLinkGuideOpenCareLink => 'افتح CareLink Personal';

  @override
  String get glucoseAnalyticsTitle => 'ملخص الجلوكوز';

  @override
  String glucoseAnalyticsDays(int days) {
    return '$days يومًا';
  }

  @override
  String get glucoseAnalyticsFailed =>
      'تعذّر تحميل ملخص الجلوكوز. اسحب للأسفل للمحاولة مرة أخرى.';

  @override
  String get glucoseAnalyticsEmpty =>
      'لا توجد قراءات مستشعر (CGM) في هذه الفترة.';

  @override
  String glucoseAnalyticsPeriod(String start, String end) {
    return '$start – $end';
  }

  @override
  String glucoseAnalyticsTimeZone(String zone) {
    return 'الأيام والساعات المحلية حسب $zone';
  }

  @override
  String glucoseAnalyticsSourceImported(String source) {
    return 'من $source: سجل مستورد وليس مباشرًا';
  }

  @override
  String glucoseAnalyticsSourceSynced(String source, String date) {
    return 'من $source، آخر مزامنة $date';
  }

  @override
  String get glucoseAnalyticsMultipleSources =>
      'يغطي أكثر من مصدر هذه الأيام. لا تُجمع قراءاتها معًا أبدًا: يُستخدم المصدر صاحب أكبر عدد من القراءات في الفترة.';

  @override
  String get glucoseAnalyticsPartial =>
      'الفترة غير مكتملة: يُحتسب الوقت حتى آخر قراءة فقط.';

  @override
  String glucoseAnalyticsSpan(String first, String last) {
    return 'القراءات من $first إلى $last';
  }

  @override
  String glucoseAnalyticsCoverage(String percent, int count) {
    return 'بيانات المستشعر لـ $percent من الوقت المرصود ($count قراءة)';
  }

  @override
  String glucoseAnalyticsGaps(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count انقطاعات أطول من 15 دقيقة',
      one: 'انقطاع واحد أطول من 15 دقيقة',
    );
    return '$_temp0';
  }

  @override
  String get glucoseAnalyticsRepresentative =>
      'البيانات كافية لملخص ممثِّل (14 يومًا على الأقل مع 70% من بيانات المستشعر).';

  @override
  String get glucoseAnalyticsDescriptive =>
      'تصف هذه الأرقام القراءات المتاحة فقط. يحتاج الملخص الممثِّل إلى 14 يومًا على الأقل مع 70% من بيانات المستشعر.';

  @override
  String get glucoseAnalyticsMean => 'متوسط الجلوكوز';

  @override
  String get glucoseAnalyticsSd => 'الانحراف المعياري';

  @override
  String get glucoseAnalyticsCv => 'التذبذب (CV)';

  @override
  String get glucoseAnalyticsGmi => 'GMI (تقدير)';

  @override
  String get glucoseAnalyticsGmiNote =>
      'يقدّر GMI قيمة A1C من متوسط جلوكوز المستشعر، وهو ليس نتيجة HbA1c مخبرية.';

  @override
  String get glucoseAnalyticsGmiSuppressed =>
      'يُعرض GMI فقط عند توفر 14 يومًا على الأقل مع 70% من بيانات المستشعر.';

  @override
  String glucoseAnalyticsMgDl(String value) {
    return '$value ملغ/دل';
  }

  @override
  String get glucoseAnalyticsRangesTitle => 'الوقت في النطاقات';

  @override
  String get glucoseAnalyticsBandVeryHigh => 'مرتفع جدًا (أعلى من 250)';

  @override
  String get glucoseAnalyticsBandHigh => 'مرتفع (181–250)';

  @override
  String get glucoseAnalyticsBandInRange => 'ضمن النطاق (70–180)';

  @override
  String get glucoseAnalyticsBandLow => 'منخفض (54–69)';

  @override
  String get glucoseAnalyticsBandVeryLow => 'منخفض جدًا (أقل من 54)';

  @override
  String get glucoseAnalyticsRangesNote =>
      'نسبة قراءات المستشعر بوحدة ملغ/دل. نطاقات قياسية من الإجماع الدولي لعام 2019 وليست أهدافًا شخصية.';

  @override
  String get glucoseAnalyticsPatternsTitle => 'أنماط متكررة';

  @override
  String glucoseAnalyticsPatternLow(
    String start,
    String end,
    int days,
    int eligible,
  ) {
    return 'انخفاضات (أقل من 70) تبدأ بين $start و$end في $days من $eligible يومًا';
  }

  @override
  String glucoseAnalyticsPatternHigh(
    String start,
    String end,
    int days,
    int eligible,
  ) {
    return 'ارتفاعات (أعلى من 250) تبدأ بين $start و$end في $days من $eligible يومًا';
  }

  @override
  String get glucoseAnalyticsPatternsNone =>
      'لم يُعثر على انخفاضات أو ارتفاعات متكررة في هذه الفترة.';

  @override
  String get glucoseAnalyticsPatternsInsufficient =>
      'لا توجد بيانات كافية لفحص كل أوقات اليوم بحثًا عن أنماط متكررة.';

  @override
  String get glucoseAnalyticsPatternsNote =>
      'تصف الأنماط البيانات السابقة فقط: نوبات لا تقل عن 15 دقيقة تتكرر في عدة أيام. وهي ليست توقعات ولا نصائح علاجية.';

  @override
  String glucoseAnalyticsComparisonTitle(int days) {
    return 'مقارنة بالأيام الـ$days السابقة';
  }

  @override
  String get glucoseAnalyticsNoPrior => 'لا توجد بيانات للفترة السابقة.';

  @override
  String glucoseAnalyticsDeltaMean(String value) {
    return 'متوسط الجلوكوز: $value ملغ/دل';
  }

  @override
  String glucoseAnalyticsDeltaTir(String value) {
    return 'الوقت ضمن النطاق: $value نقطة مئوية';
  }

  @override
  String glucoseAnalyticsDeltaTbr(String value) {
    return 'الوقت تحت النطاق: $value نقطة مئوية';
  }

  @override
  String glucoseAnalyticsDeltaTar(String value) {
    return 'الوقت فوق النطاق: $value نقطة مئوية';
  }

  @override
  String glucoseAnalyticsPreviousCoverage(String percent) {
    return 'بيانات المستشعر في الفترة السابقة: $percent';
  }

  @override
  String get glucoseAnalyticsComparisonLimited =>
      'إحدى الفترتين على الأقل بياناتها قليلة، لذلك تصف هذه الفروق القراءات المتاحة فقط.';

  @override
  String get glucoseAnalyticsTreatmentsTitle =>
      'الإنسولين والكربوهيدرات (للسياق)';

  @override
  String glucoseAnalyticsTreatmentsRow(
    String source,
    int boluses,
    String units,
    int entries,
    String grams,
  ) {
    return '$source: $boluses جرعة بولس، $units وحدة مُعطاة؛ $entries إدخال كربوهيدرات، $grams غ';
  }

  @override
  String get glucoseAnalyticsTreatmentsSeparate =>
      'تُعرض المصادر منفصلة لأن تطابق إدخالاتها غير مؤكد.';

  @override
  String get glucoseAnalyticsTreatmentsNote =>
      'إنسولين البولس فقط. لا يشمل الإنسولين القاعدي، لذا فهذا ليس إجمالي الجرعة اليومية.';

  @override
  String glucoseAnalyticsMeterNote(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          '$count قراءات من جهاز وخز الإصبع ليست جزءًا من أرقام المستشعر هذه.',
      one: 'قراءة واحدة من جهاز وخز الإصبع ليست جزءًا من أرقام المستشعر هذه.',
    );
    return '$_temp0';
  }

  @override
  String get glucoseAnalyticsDaysTitle => 'يومًا بيوم';

  @override
  String glucoseAnalyticsDayRow(String mean, String tir, String coverage) {
    return 'المتوسط $mean ملغ/دل · ضمن النطاق $tir · البيانات $coverage';
  }

  @override
  String get glucoseAnalyticsPartialDay => 'يوم جزئي';

  @override
  String get glucoseAnalyticsNoData => 'لا توجد بيانات';

  @override
  String get glucoseAnalyticsHoursTitle => 'حسب وقت اليوم';

  @override
  String glucoseAnalyticsHourRow(String median, String tir) {
    return 'الوسيط $median ملغ/دل · ضمن النطاق $tir';
  }

  @override
  String get glucoseAnalyticsSourceAuto => 'تلقائي';

  @override
  String glucoseAnalyticsExcludedAfterEnd(String source, int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count قراءات أحدث',
      one: 'قراءة أحدث واحدة',
    );
    return 'لدى $source $_temp0 بعد نهاية هذه البيانات. لم تُضمَّن؛ اختر $source لعرضها.';
  }

  @override
  String glucoseAnalyticsExcludedInGaps(String source, int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count قراءات',
      one: 'قراءة واحدة',
    );
    return 'لدى $source $_temp0 خلال انقطاعات هذه البيانات. لم تُضمَّن؛ اختر $source لعرضها.';
  }

  @override
  String get mealsTitle => 'الوجبات';

  @override
  String get mealsLogMeal => 'تسجيل وجبة';

  @override
  String get mealsMyMeals => 'وجباتي';

  @override
  String get mealsPromptsFailed => 'تعذّر تحميل اقتراحات الوجبات.';

  @override
  String mealsSuggestionTitle(String grams, String ago) {
    return 'سُجّل $grams من الكربوهيدرات $ago. ماذا أكلت؟';
  }

  @override
  String get mealsSuggestionNote =>
      'هذه كمية الكربوهيدرات المسجّلة وليست قيمة غذائية مؤكدة، وقد لا تكون وجبة.';

  @override
  String mealsSuggestionLinkQuestion(String meal, String time) {
    return 'هل هذه وجبة $meal التي سجّلتها في $time؟';
  }

  @override
  String get mealsSuggestionLink => 'نعم، اربطها';

  @override
  String get mealsSuggestionWhatDidYouEat => 'اختيار الوجبة';

  @override
  String get mealsSuggestionNotAMeal => 'ليست وجبة';

  @override
  String mealsSuggestionMore(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count إدخالات حديثة أخرى',
      one: 'إدخال حديث آخر',
    );
    return '$_temp0';
  }

  @override
  String get mealsSkip => 'تخطٍّ';

  @override
  String get mealsActionFailed => 'لم تنجح العملية. حاول مرة أخرى.';

  @override
  String get mealsUnnamed => 'وجبة';

  @override
  String mealsQuestionHigh(String meal, String from, String to) {
    return 'لاحظنا ارتفاعًا في الجلوكوز بعد $meal بين $from و$to. هل تناولت شيئًا آخر خلال هذا الوقت؟';
  }

  @override
  String mealsQuestionLow(String meal, String from, String to) {
    return 'لاحظنا انخفاضًا في الجلوكوز بعد $meal بين $from و$to. هل كان هناك طعام آخر أو نشاط أو إنسولين أو أي شيء آخر خلال هذا الوقت؟';
  }

  @override
  String get mealsQuestionAnswer => 'الإجابة';

  @override
  String get mealsContextTitle => 'هل حدث شيء آخر حول هذه الوجبة؟';

  @override
  String get mealsContextNote => 'اختياري. إجابتك تصف ما حدث ولا تُثبت سببًا.';

  @override
  String get mealsAnswerAdditionalFood => 'تناولت شيئًا آخر';

  @override
  String get mealsAnswerNoAdditionalFood => 'لا طعام إضافي ولا عامل آخر';

  @override
  String get mealsAnswerOtherFactor => 'عامل آخر';

  @override
  String get mealsAnswerNotSure => 'لست متأكدًا';

  @override
  String get mealsFoodTimeUnknown => 'الوقت غير معروف';

  @override
  String mealsFoodTimeAbout(String time) {
    return 'حوالي $time';
  }

  @override
  String get mealsFoodTimePick => 'تحديد الوقت التقريبي';

  @override
  String get mealsFoodDescription => 'ما هو؟ (اختياري)';

  @override
  String get mealsNoteLabel => 'ملاحظة (اختياري)';

  @override
  String get mealsFactorActivity => 'نشاط';

  @override
  String get mealsFactorInsulin => 'إنسولين إضافي';

  @override
  String get mealsFactorIllness => 'مرض أو توتر';

  @override
  String get mealsFactorDevice => 'مشكلة في المضخة أو المستشعر';

  @override
  String get mealsFactorOther => 'أخرى';

  @override
  String get mealsSave => 'حفظ';

  @override
  String get mealsCancel => 'إلغاء';

  @override
  String get mealsRetry => 'إعادة المحاولة';

  @override
  String mealsGrams(String value) {
    return '$value غ';
  }

  @override
  String get mealsGramsUnit => 'غ';

  @override
  String get mealsJustNow => 'الآن';

  @override
  String mealsMinutesAgo(int minutes) {
    String _temp0 = intl.Intl.pluralLogic(
      minutes,
      locale: localeName,
      other: 'قبل $minutes دقيقة',
      one: 'قبل دقيقة',
    );
    return '$_temp0';
  }

  @override
  String mealsHoursAgo(int hours) {
    String _temp0 = intl.Intl.pluralLogic(
      hours,
      locale: localeName,
      other: 'قبل $hours ساعات',
      one: 'قبل ساعة',
    );
    return '$_temp0';
  }

  @override
  String mealsRecordedEntry(String grams, String time) {
    return 'الإدخال المسجّل: $grams من الكربوهيدرات في $time.';
  }

  @override
  String get mealsWhichMeal => 'أي وجبة؟';

  @override
  String get mealsSearchOrCreate => 'ابحث أو اكتب اسم وجبة جديدة';

  @override
  String get mealsLibraryFailed => 'تعذّر تحميل وجباتك المحفوظة.';

  @override
  String mealsCreateNamed(String name) {
    return 'إضافة «$name»';
  }

  @override
  String get mealsWhenEaten => 'متى أكلت؟';

  @override
  String get mealsChangeTime => 'تغيير';

  @override
  String get mealsCarbsOptional => 'الكربوهيدرات (اختياري)';

  @override
  String get mealsCarbsUnknownHint =>
      'اتركه فارغًا إن لم تكن تعرف، ولن يُحتسب صفرًا.';

  @override
  String get mealsCarbsRecordedHint => 'من الإدخال المسجّل';

  @override
  String get mealsCarbsEditedHint =>
      'أدخلته أنت (تُحفظ الكمية المسجّلة بشكل منفصل)';

  @override
  String get mealsCarbsInvalid => 'أدخل كمية بين 0 و500 غ أو اتركها فارغة.';

  @override
  String get mealsAlreadyLogged =>
      'هذا الإدخال لديه قرار أو وجبة مسجّلة بالفعل.';

  @override
  String get mealsSuggestionExpired =>
      'انتهت صلاحية هذا الاقتراح. ما زال بإمكانك تسجيل الوجبة يدويًا.';

  @override
  String get mealsTimeInvalid =>
      'تحقّق من وقت الوجبة: لا يمكن أن يكون في المستقبل أو قبل أكثر من سنة.';

  @override
  String get mealsPromptsSetting => 'اقتراحات الوجبات والأسئلة';

  @override
  String get mealsPromptsSettingNote =>
      'تظهر فقط في شاشة السكر أثناء استخدامك للتطبيق.';

  @override
  String get mealsHistoryFailed => 'تعذّر تحميل سجل وجباتك.';

  @override
  String get mealsHistoryEmpty => 'لا توجد وجبات مسجّلة في آخر 30 يومًا.';

  @override
  String get mealsCarbsNotRecorded => 'الكربوهيدرات غير مسجّلة';

  @override
  String get mealsDetailTitle => 'الوجبة';

  @override
  String get mealsEditLog => 'تعديل الكربوهيدرات';

  @override
  String get mealsRenameMeal => 'إعادة تسمية الوجبة';

  @override
  String get mealsDeleteLog => 'حذف هذا التسجيل';

  @override
  String get mealsDeleteConfirm =>
      'حذف تسجيل هذه الوجبة؟ تبقى الوجبة المحفوظة وبيانات الجلوكوز المسجّلة.';

  @override
  String get mealsNameExists => 'لديك وجبة بهذا الاسم بالفعل.';

  @override
  String get mealsLogNotFound => 'لم يعد تسجيل هذه الوجبة موجودًا.';

  @override
  String get mealsResponseFailed => 'تعذّر تحميل استجابة الجلوكوز.';

  @override
  String mealsEatenAt(String time) {
    return 'وقت الأكل: $time';
  }

  @override
  String mealsRecordedAt(String time) {
    return 'وقت إدخال الكربوهيدرات المسجّل: $time';
  }

  @override
  String mealsCarbsRecorded(String grams) {
    return '$grams من الكربوهيدرات (مسجّلة)';
  }

  @override
  String mealsCarbsEntered(String grams) {
    return '$grams من الكربوهيدرات (أدخلتها أنت)';
  }

  @override
  String get mealsMeasurementAwaiting =>
      'بانتظار بيانات الجلوكوز بعد هذه الوجبة.';

  @override
  String get mealsMeasurementPartial =>
      'مرصودة جزئيًا: لم تكتمل نافذة الساعات الأربع بعد.';

  @override
  String get mealsMeasurementAvailable =>
      'مرصودة خلال الساعات الأربع بعد الوجبة.';

  @override
  String get mealsMeasurementInsufficient =>
      'لا توجد بيانات جلوكوز كافية في الساعات الأربع بعد هذه الوجبة.';

  @override
  String mealsSource(String source) {
    return 'الجلوكوز من $source';
  }

  @override
  String mealsSourceImported(String source) {
    return 'الجلوكوز من $source (سجل مستورد وليس مباشرًا)';
  }

  @override
  String get mealsOtherSourceNote =>
      'يحتوي مصدر آخر أيضًا على قراءات في هذه النافذة. لا تُدمج المصادر أبدًا.';

  @override
  String get mealsSourceEvidenceChanged =>
      'تغيّر إدخال الكربوهيدرات المسجّل أو حُذف من مصدره. يبقى تسجيلك محفوظًا.';

  @override
  String get mealsChartLabel =>
      'قراءات الجلوكوز من 30 دقيقة قبل الوجبة حتى 4 ساعات بعدها';

  @override
  String get mealsObservedTitle => 'الجلوكوز المرصود';

  @override
  String mealsBaseline(String value, String time) {
    return 'قبل الوجبة: $value ملغ/دل في $time';
  }

  @override
  String get mealsNoBaseline => 'لا توجد قراءة خلال 15 دقيقة قبل الوجبة.';

  @override
  String mealsHourLabel(int hour) {
    return '+$hour س';
  }

  @override
  String mealsMilestoneValue(String value, String delta, String time) {
    return '$value ملغ/دل ($delta) في $time';
  }

  @override
  String get mealsMilestoneComparable => 'قابلة للمقارنة';

  @override
  String get mealsMilestonePending => 'قيد الانتظار';

  @override
  String get mealsMilestoneMissing => 'لا توجد قراءة قرب هذا الوقت';

  @override
  String get mealsMilestoneNoBaseline =>
      'معروضة دون مقارنة: لا قراءة قبل الوجبة';

  @override
  String get mealsMilestoneLowCoverage => 'معروضة دون مقارنة: بيانات قليلة';

  @override
  String get mealsMilestonePrior =>
      'معروضة دون مقارنة: تناول سابق خلال 4 ساعات';

  @override
  String get mealsMilestoneOverlap => 'معروضة دون مقارنة: بعد تناول آخر';

  @override
  String get mealsMilestoneFactor => 'معروضة دون مقارنة: أُبلغ عن عامل آخر';

  @override
  String get mealsMilestoneUnknown => 'معروضة دون مقارنة: السياق غير واضح';

  @override
  String mealsUsablePeak(int minutes, String value) {
    return 'قبل التناول التالي ($minutes دقيقة): أعلى قيمة مرصودة $value ملغ/دل';
  }

  @override
  String mealsFullPeakOverlapping(String value) {
    return 'النافذة المرصودة كاملة: أعلى قيمة $value ملغ/دل (تشمل وقتًا بعد تناول آخر)';
  }

  @override
  String mealsFullPeak(String value, int minutes) {
    return 'أعلى قيمة مرصودة $value ملغ/دل خلال $minutes دقيقة';
  }

  @override
  String get mealsInsulinTitle => 'الإنسولين المسجّل (للسياق)';

  @override
  String mealsInsulinRow(
    String source,
    int linked,
    String linkedUnits,
    int other,
    String otherUnits,
  ) {
    String _temp0 = intl.Intl.pluralLogic(
      linked,
      locale: localeName,
      other: '$linked جرعات وجبة',
      one: 'جرعة وجبة واحدة',
      zero: 'لا جرعة وجبة',
    );
    String _temp1 = intl.Intl.pluralLogic(
      other,
      locale: localeName,
      other: '$other جرعات أخرى',
      one: 'جرعة أخرى واحدة',
      zero: 'لا جرعات أخرى',
    );
    return '$source: $_temp0 ($linkedUnits وحدة)؛ $_temp1 ($otherUnits وحدة) في النافذة';
  }

  @override
  String get mealsInsulinNote =>
      'سجلات جرعات البولس المُعطاة فقط ولكل مصدر على حدة. لا يشمل الإنسولين القاعدي، لذا فهذا ليس إجمالي جرعة.';

  @override
  String get mealsAddContext => 'إضافة سياق';

  @override
  String get mealsChangeContext => 'تغيير السياق';

  @override
  String get mealsSafetyNote =>
      'للمعلومات فقط. هذا ليس نصيحة طبية ولا يغني عن تنبيهات المستشعر أو المضخة. يمكنك مناقشة الملاحظات المتكررة وتوقيت الكربوهيدرات والإنسولين المسجّل مع فريق رعايتك.';

  @override
  String get mealsContextUnknownTime =>
      'أبلغت عن طعام إضافي في وقت غير معروف، لذلك تُعرض القيم دون مقارنة.';

  @override
  String get mealsContextPriorMeal =>
      'سُجّلت وجبة أو وجبة خفيفة أخرى خلال 4 ساعات قبل هذه الوجبة.';

  @override
  String get mealsContextOverlap =>
      'سُجّلت وجبة أو وجبة خفيفة أخرى خلال هذه النافذة؛ تُعرض القيم اللاحقة دون مقارنة.';

  @override
  String get mealsContextUnknown =>
      'توجد إدخالات كربوهيدرات أخرى أو إجابة غير واضحة حول هذه الوجبة، لذلك لا تُقارن بعض القيم.';

  @override
  String get mealsContextFactors => 'أبلغت عن عامل آخر خلال هذه النافذة.';

  @override
  String get mealsContextNoFood =>
      'أبلغت بعدم تناول طعام إضافي. قد تكون هناك عوامل أخرى أسهمت مع ذلك.';

  @override
  String get mealsContextUnverified =>
      'لا يوجد تناول آخر مسجّل، لكن ذلك غير مؤكد.';

  @override
  String mealsInsightRecorded(String meal) {
    return 'سجّلت $meal.';
  }

  @override
  String mealsInsightRecordedCarbs(String meal, String grams) {
    return 'سجّلت $meal مع $grams من الكربوهيدرات.';
  }

  @override
  String mealsInsightPeak(String baseline, String peak, int minutes) {
    return 'انتقل الجلوكوز من $baseline إلى أعلى قيمة مرصودة $peak ملغ/دل خلال $minutes دقيقة من المراقبة.';
  }

  @override
  String mealsInsightPeakBeforeNext(String baseline, String peak, int minutes) {
    return 'انتقل الجلوكوز من $baseline إلى أعلى قيمة مرصودة $peak ملغ/دل خلال $minutes دقيقة قبل التناول المسجّل التالي.';
  }

  @override
  String mealsInsightMealBolus(int count, String units, String source) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'سُجّلت $count جرعات وجبة مُعطاة (مجموعها $units وحدة) في $source.',
      one: 'سُجّلت جرعة وجبة مُعطاة قدرها $units وحدة في $source.',
    );
    return '$_temp0';
  }

  @override
  String get mealsInsightNoFood =>
      'أبلغت بعدم تناول طعام إضافي. قد تكون هناك عوامل أخرى أسهمت مع ذلك.';

  @override
  String get mealsComparisonTitle => 'مقارنة بمناسبات مشابهة';

  @override
  String mealsComparisonSimilarCarbs(String from, String to, int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count مناسبات',
      one: 'مناسبة واحدة',
    );
    return 'الوجبة نفسها مع $from–$to غ من الكربوهيدرات المسجّلة: $_temp0 وُجدت في آخر 180 يومًا (يُبحث في أحدث 500 سجل لهذه الوجبة كحد أقصى، لذا قد تُستبعد مناسبات أقدم). الكميات المتشابهة لا تعني حصصًا متطابقة.';
  }

  @override
  String mealsComparisonUnknownCarbs(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count مناسبات',
      one: 'مناسبة واحدة',
    );
    return 'الوجبة نفسها دون كربوهيدرات مسجّلة: $_temp0 وُجدت في آخر 180 يومًا (يُبحث في أحدث 500 سجل لهذه الوجبة كحد أقصى، لذا قد تُستبعد مناسبات أقدم).';
  }

  @override
  String get mealsComparisonInsufficient =>
      'لا توجد مناسبات كافية للمقارنة بعد (يلزم 2 على الأقل).';

  @override
  String get mealsComparisonOutsideHorizon =>
      'هذه المناسبة أقدم من 180 يومًا، لذلك لا تُقارَن بمناسبات أخرى. ما زالت استجابتها الخاصة معروضة.';

  @override
  String mealsComparisonHour(int hour, String mean, int n, int excluded) {
    return '+$hour س: متوسط $mean ملغ/دل من $n مناسبات قابلة للمقارنة ($excluded غير مُقارَنة)';
  }

  @override
  String mealsComparisonHourFew(int hour, int n) {
    return '+$hour س: $n قابلة للمقارنة (أقل من أن يُحسب متوسط)';
  }

  @override
  String get mealsComparisonFailed => 'تعذّر تحميل المقارنة.';

  @override
  String get mealsComparisonNote =>
      'تُحفظ المناسبات التي تلت تناولًا آخر أو أُبلغ فيها عن عوامل أخرى لكنها لا تُقارن.';

  @override
  String mealsRecurringHigh(int affected, int eligible, int hours) {
    return 'لوحظ ارتفاع مستمر في $affected من $eligible مناسبات مسجّلة قابلة للمقارنة، رُصدت كل منها لمدة $hours ساعات بعد الوجبة.';
  }

  @override
  String mealsRecurringLow(int affected, int eligible, int hours) {
    return 'لوحظ انخفاض مستمر في $affected من $eligible مناسبات مسجّلة قابلة للمقارنة، رُصدت كل منها لمدة $hours ساعات بعد الوجبة.';
  }

  @override
  String get mealsRecurringNoFood =>
      'لم يُبلَغ عن تناول إضافي في هذه المناسبات.';

  @override
  String mealsNotRecurringHigh(int eligible, int hours) {
    return 'لا يوجد ارتفاع مستمر متكرر بين $eligible مناسبات قابلة للمقارنة رُصدت لمدة $hours ساعات. هذا لا يعني أن الوجبة آمنة أو غير آمنة.';
  }

  @override
  String mealsNotRecurringLow(int eligible, int hours) {
    return 'لا يوجد انخفاض مستمر متكرر بين $eligible مناسبات قابلة للمقارنة رُصدت لمدة $hours ساعات. هذا لا يعني أن الوجبة آمنة أو غير آمنة.';
  }

  @override
  String get mealsRecurrenceInsufficient =>
      'لا توجد مناسبات كافية للمقارنة بعد للبحث عن نمط متكرر (يلزم 3 على الأقل).';

  @override
  String mealsRecurrenceNotCounted(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'لم تُحتسب $count مناسبات أخرى',
      one: 'لم تُحتسب مناسبة أخرى واحدة',
    );
    return '$_temp0 (تناول آخر، أو عامل مُبلَغ عنه، أو سياق غير واضح، أو بيانات ناقصة).';
  }

  @override
  String get glucoseTabOverview => 'نظرة عامة';

  @override
  String get glucoseTabTrends => 'الاتجاهات';

  @override
  String get glucoseTabMeals => 'الوجبات';

  @override
  String get glucoseDataSourcesTitle => 'مصادر البيانات';

  @override
  String get glucoseDataSourcesManage => 'إدارة مصادر البيانات';

  @override
  String get glucoseDataSourcesNightscoutOff =>
      'ربط Nightscout غير متاح على هذا الخادم. ما زال بإمكانك استيراد ملف CareLink CSV.';

  @override
  String glucoseOverviewNightscoutStatus(String state) {
    return 'Nightscout: $state';
  }

  @override
  String get glucoseOverviewNightscoutUnknown =>
      'تعذّر التحقق من حالة Nightscout الآن.';

  @override
  String get glucoseOverviewNotLive =>
      'يعرض RepoCare القراءات المحفوظة. تُنسخ بيانات Nightscout على فترات، ولا تتحدّث ملفات CSV المستوردة من تلقاء نفسها؛ لا شيء هنا تنبيه لحظي.';

  @override
  String get glucoseOverviewNoDataTitle => 'لا توجد بيانات جلوكوز بعد';

  @override
  String get glucoseOverviewNoDataBody =>
      'استورد ملف تصدير CareLink CSV أو اربط موقع Nightscout لعرض سجل الجلوكوز هنا.';

  @override
  String get glucoseOverviewImportCsv => 'استيراد CareLink CSV';

  @override
  String get glucoseOverviewConnectNightscout => 'ربط Nightscout';

  @override
  String get glucoseOverviewLatestTitle => 'آخر قيمة مسجّلة';

  @override
  String glucoseOverviewLatestMeasured(String time) {
    return 'قيست $time';
  }

  @override
  String glucoseOverviewLatestSource(String source) {
    return 'المصدر: $source';
  }

  @override
  String get glucoseOverviewLatestStored =>
      'هذه أحدث قراءة محفوظة، وليست قيمة لحظية.';

  @override
  String get glucoseOverviewMealsTitle => 'من وجباتك';

  @override
  String get glucoseOverviewOpenMeals => 'فتح الوجبات';

  @override
  String get glucoseHighlightsTitle => 'أبرز الملاحظات';

  @override
  String get glucoseHighlightsEmpty =>
      'لا توجد ملاحظات بارزة بعد. تظهر الملاحظة فقط عندما تدعمها البيانات المحفوظة.';

  @override
  String glucoseHighlightChangeTitle(int days) {
    return 'آخر $days يومًا مقارنة بالـ $days يومًا السابقة';
  }

  @override
  String glucoseHighlightPeriods(String a, String b) {
    return 'أ: $a · ب: $b';
  }

  @override
  String get glucoseHighlightLimited => 'مقارنة محدودة: راجع التفاصيل.';

  @override
  String get glucoseHighlightPatternTitle => 'نمط متكرر في وقت معيّن من اليوم';

  @override
  String glucoseHighlightPatternPeriod(String period) {
    return 'خلال $period';
  }

  @override
  String get glucoseHighlightDetails => 'التفاصيل';

  @override
  String get glucoseTrendsNoData =>
      'تظهر الاتجاهات بعد استيراد ملف CareLink CSV أو ربط Nightscout.';

  @override
  String get glucoseMealsUnavailable =>
      'تسجيل الوجبات غير مفعّل على هذا الخادم.';

  @override
  String get glucoseMealsRecentTitle => 'الوجبات الأخيرة';

  @override
  String get glucoseMealsAllAndSettings => 'كل الوجبات وإعدادات التذكيرات';

  @override
  String get glucoseCompareTitle => 'مقارنة الفترات';

  @override
  String get glucoseCompareActionBody =>
      'قارن فترتين متساويتين من 7 أو 14 أو 30 يومًا من المصدر نفسه.';

  @override
  String get glucoseCompareLength => 'المدة';

  @override
  String get glucoseComparePeriods => 'الفترات';

  @override
  String get glucoseCompareModeAutomatic => 'الأحدث مقابل السابقة';

  @override
  String get glucoseCompareModeCustom => 'اختيار التواريخ';

  @override
  String get glucoseCompareSource => 'المصدر';

  @override
  String glucoseCompareSourceNumbered(String source, int number) {
    return '$source $number';
  }

  @override
  String get glucoseComparePeriodAStart => 'بداية الفترة أ (المختارة)';

  @override
  String get glucoseComparePeriodBStart => 'بداية الفترة ب (المرجعية)';

  @override
  String get glucoseComparePickDate => 'اختر تاريخًا';

  @override
  String get glucoseCompareProblemMissing => 'اختر تاريخ بداية لكلتا الفترتين.';

  @override
  String get glucoseCompareProblemAFuture =>
      'ستنتهي الفترة أ بعد اليوم. اختر بداية أبكر.';

  @override
  String get glucoseCompareProblemBFuture =>
      'ستنتهي الفترة ب بعد اليوم. اختر بداية أبكر.';

  @override
  String get glucoseCompareProblemOverlap =>
      'تشترك الفترتان في أيام. اختر فترتين غير متداخلتين.';

  @override
  String get glucoseCompareErrorFuture =>
      'ستنتهي إحدى الفترتين بعد اليوم في المنطقة الزمنية المختارة. اختر بداية أبكر.';

  @override
  String get glucoseCompareErrorTooOld =>
      'يمكن أن تبدأ الفترات قبل 3 سنوات كحد أقصى.';

  @override
  String get glucoseCompareNotAvailable =>
      'مقارنة الفترات غير متاحة على هذا الخادم.';

  @override
  String get glucoseCompareFailed => 'تعذّر تحميل المقارنة.';

  @override
  String get glucoseCompareNoValue => 'غير متاح';

  @override
  String get glucoseCompareShortA => 'أ';

  @override
  String get glucoseCompareShortB => 'ب';

  @override
  String get glucoseCompareShortBoth => 'كلتا الفترتين';

  @override
  String glucoseCompareLabelA(String range) {
    return 'أ (المختارة): $range';
  }

  @override
  String glucoseCompareLabelB(String range) {
    return 'ب (المرجعية): $range';
  }

  @override
  String glucoseCompareObserved(
    String observed,
    int days,
    String coverage,
    String requested,
  ) {
    return 'رُصد $observed من $days يومًا · تغطي القراءات $coverage من الوقت المرصود ($requested من الفترة كاملة)';
  }

  @override
  String glucoseCompareDaysNotObserved(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count أيام لم تُرصد',
      one: 'يوم واحد لم يُرصد بعد',
    );
    return '$_temp0';
  }

  @override
  String glucoseCompareDaysWithoutReadings(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count أيام مرصودة بلا قراءات',
      one: 'يوم مرصود واحد بلا قراءات',
    );
    return '$_temp0';
  }

  @override
  String get glucoseCompareDirection => 'التغييرات = أ ناقص ب.';

  @override
  String get glucoseCompareImported => 'سجل مستورد: ليس لحظيًا.';

  @override
  String get glucoseCompareBestSource =>
      'اختير لأنه يملك أكمل البيانات في كلتا الفترتين. لا تُدمج المصادر أبدًا.';

  @override
  String glucoseCompareOtherSources(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count مصادر أخرى لديها بيانات في هاتين الفترتين؛ ولا تُدمج.',
      one: 'مصدر آخر واحد لديه بيانات في هاتين الفترتين؛ ولا يُدمج.',
    );
    return '$_temp0';
  }

  @override
  String get glucoseCompareNoCommonTitle => 'لا توجد بيانات قابلة للمقارنة';

  @override
  String get glucoseCompareNoCommonAuto =>
      'لا يوجد مصدر واحد لديه قراءات في كلتا الفترتين. لا تُدمج المصادر أبدًا. اختر تواريخ أخرى أو مصدرًا آخر.';

  @override
  String get glucoseCompareNoCommonRequested =>
      'المصدر المختار ليس لديه قراءات في فترة واحدة على الأقل. لا يُستخدم مصدر آخر بدلًا منه.';

  @override
  String glucoseCompareCandidate(String source, int a, int b) {
    return '$source: $a قراءة في أ، و$b في ب';
  }

  @override
  String get glucoseCompareSummaryTitle => 'ما الذي تغيّر';

  @override
  String get glucoseCompareDetailsTitle => 'التفاصيل';

  @override
  String get glucoseCompareBelowRange => 'تحت النطاق (أقل من 70 ملغ/دل)';

  @override
  String get glucoseCompareAboveRange => 'فوق النطاق (أعلى من 180 ملغ/دل)';

  @override
  String get glucoseCompareCoverage => 'تغطية الوقت المرصود';

  @override
  String get glucoseCompareGmiWithheld =>
      'لا يُقارن مؤشر GMI إلا عندما تكون كل فترة 14 يومًا على الأقل بتغطية 70%.';

  @override
  String glucoseComparePp(String value) {
    return '$value نقطة مئوية';
  }

  @override
  String glucoseCompareRowValues(String a, String b, String change) {
    return 'أ $a · ب $b · التغيير $change';
  }

  @override
  String glucoseCompareRowValuesNoChange(String a, String b) {
    return 'أ $a · ب $b';
  }

  @override
  String get glucoseCompareTirTitle => 'الوقت ضمن النطاق (70–180 ملغ/دل)';

  @override
  String glucoseCompareTirChange(String change) {
    return 'التغيير: $change نقطة مئوية';
  }

  @override
  String glucoseCompareTirSemantics(String a, String b, String change) {
    return 'الوقت ضمن النطاق: أ $a، ب $b، التغيير $change نقطة مئوية';
  }

  @override
  String glucoseCompareNoteTirRose(String from, String to, String change) {
    return 'ارتفع الوقت ضمن النطاق من $from إلى $to ($change نقطة مئوية).';
  }

  @override
  String glucoseCompareNoteTirFell(String from, String to, String change) {
    return 'انخفض الوقت ضمن النطاق من $from إلى $to ($change نقطة مئوية).';
  }

  @override
  String glucoseCompareNoteTirSimilar(String a, String b, String change) {
    return 'كان الوقت ضمن النطاق متقاربًا: $a في أ و$b في ب ($change نقطة مئوية).';
  }

  @override
  String glucoseCompareNoteTbrRose(String from, String to) {
    return 'ارتفع الوقت تحت النطاق من $from إلى $to.';
  }

  @override
  String glucoseCompareNoteTbrFell(String from, String to) {
    return 'انخفض الوقت تحت النطاق من $from إلى $to.';
  }

  @override
  String glucoseCompareNoteVeryLowRose(String from, String to) {
    return 'ارتفع الوقت تحت 54 ملغ/دل من $from إلى $to.';
  }

  @override
  String get glucoseCompareLimitationsTitle => 'حدود المقارنة';

  @override
  String get glucoseCompareLimitNotRepresentativeBoth =>
      'لا تستوفي أيٌّ من الفترتين معيار 14 يومًا وتغطية 70%، لذا تصف الأرقام الأيام المسجّلة فقط.';

  @override
  String glucoseCompareLimitNotRepresentative(String period) {
    return 'الفترة $period لا تستوفي معيار 14 يومًا وتغطية 70%؛ تصف أرقامها الأيام المسجّلة فقط.';
  }

  @override
  String glucoseCompareLimitLowCoverage(String period, String coverage) {
    return 'الفترة $period لديها قراءات لـ $coverage فقط من وقتها المرصود.';
  }

  @override
  String glucoseCompareLimitFewerDays(String period, String a, String b) {
    return 'المقارنة محدودة لأن أيامًا أقل رُصدت في الفترة $period ($a يومًا في أ، و$b في ب).';
  }

  @override
  String glucoseCompareLimitCoverageDiffers(String a, String b) {
    return 'تختلف التغطية بين الفترتين ($a في أ، و$b في ب).';
  }

  @override
  String glucoseCompareLimitPartial(String period) {
    return 'الفترة $period غير مرصودة بالكامل: تنتهي اليوم أو بعد انتهاء البيانات المحفوظة.';
  }

  @override
  String glucoseCompareLimitIrregular(String period) {
    return 'تصل القراءات في الفترة $period على فترات غير منتظمة.';
  }

  @override
  String get glucoseComparePatternsTitle => 'أنماط متكررة حسب وقت اليوم';

  @override
  String get glucoseComparePatternsNone =>
      'لم يُكتشف نمط متكرر في أيٍّ من الفترتين.';

  @override
  String glucoseComparePatternLow(String threshold, String start, String end) {
    return 'انخفاضات تحت $threshold ملغ/دل تبدأ $start–$end';
  }

  @override
  String glucoseComparePatternHigh(String threshold, String start, String end) {
    return 'ارتفاعات فوق $threshold ملغ/دل تبدأ $start–$end';
  }

  @override
  String glucoseComparePatternDetected(
    String period,
    int affected,
    int eligible,
  ) {
    return '$period: في $affected من $eligible أيام مؤهلة';
  }

  @override
  String glucoseComparePatternNotDetected(String period, int eligible) {
    return '$period: غير متكرر ($eligible أيام مؤهلة)';
  }

  @override
  String glucoseComparePatternInsufficient(String period, int eligible) {
    return '$period: البيانات غير كافية للحكم ($eligible أيام مؤهلة)';
  }

  @override
  String get glucoseCompareDisclaimer =>
      'يصف هذا القراءات المسجّلة فقط. وهو ليس درجة صحية ولا تشخيصًا ولا نصيحة علاجية، وانخفاض المتوسط وحده لا يعني تحكّمًا أفضل.';

  @override
  String get glucoseAnalyticsDailyTirTitle => 'الوقت ضمن النطاق لكل يوم';

  @override
  String glucoseAnalyticsDailyTirNote(String start, String end) {
    return 'من $start إلى $end. العلامة الرمادية القصيرة يوم بلا قراءات، وليست 0%.';
  }

  @override
  String glucoseAnalyticsDailyTirSemantics(
    String start,
    String end,
    int missing,
  ) {
    return 'الوقت ضمن النطاق يوميًا من $start إلى $end؛ $missing أيام بلا قراءات';
  }

  @override
  String get dashboardDailyAverage => 'متوسط يومي';

  @override
  String dashboardSleepEnded(String time) {
    return 'انتهى $time';
  }

  @override
  String get dashboardSleepDuration => 'مدة النوم';

  @override
  String get dashboardNoRecentReadings => 'لا توجد قراءات حديثة بعد';
}
