// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppLocalizationsEn extends AppLocalizations {
  AppLocalizationsEn([String locale = 'en']) : super(locale);

  @override
  String get appTitle => 'RepoCare';

  @override
  String get backTooltip => 'Back';

  @override
  String get repoCareBrand => 'RepoCare';

  @override
  String get smartHealthcare => 'Smart healthcare';

  @override
  String get splashAiHealthBadge => 'AI Health';

  @override
  String get splashTitleYourHealth => 'Your health\n';

  @override
  String get splashTitleIntelligently => 'intelligently\n';

  @override
  String get splashTitleUnderstood => 'understood';

  @override
  String get splashDescription =>
      'Lab reports, sensor data, and AI insights - all in one secure space.';

  @override
  String get getStarted => 'Get started';

  @override
  String get alreadyHaveAccount => 'I already have an account';

  @override
  String get splashDisclaimer =>
      'RepoCare provides educational information, not medical diagnosis. Always consult a clinician.';

  @override
  String get heartRate => 'Heart rate';

  @override
  String get beatsPerMinute => 'bpm';

  @override
  String get sensorLive => 'Sensor live';

  @override
  String get loginWelcomeBack => 'Welcome back';

  @override
  String get loginSubtitle => 'Let\'s check in on your health.';

  @override
  String get email => 'Email';

  @override
  String get emailHint => 'ahmed@example.com';

  @override
  String get password => 'Password';

  @override
  String get passwordHint => 'Enter your password';

  @override
  String get forgotPassword => 'Forgot password?';

  @override
  String get loginButton => 'Log in';

  @override
  String get newHere => 'New here?';

  @override
  String get createAccount => 'Create account';

  @override
  String get continueButton => 'Continue';

  @override
  String registerStepLabel(int currentStep, int totalSteps) {
    return 'STEP $currentStep OF $totalSteps';
  }

  @override
  String authStepLabel(int currentStep, int totalSteps) {
    return 'Step $currentStep of $totalSteps';
  }

  @override
  String get stepAccount => 'Account';

  @override
  String get stepProfile => 'Profile';

  @override
  String get stepHealth => 'Health';

  @override
  String get registerAccountTitle => 'Account info';

  @override
  String get registerAccountSubtitle => 'Start with the basics.';

  @override
  String get fullName => 'Full name';

  @override
  String get fullNameHint => 'Ahmed';

  @override
  String get passwordMinHint => 'At least 8 characters';

  @override
  String get confirmPassword => 'Confirm password';

  @override
  String get confirmPasswordHint => 'Re-enter your password';

  @override
  String get secureAccountTitle => 'Secure account';

  @override
  String get secureAccountDescription =>
      'Encrypted at rest and in transit. You\'re in control.';

  @override
  String get registerPersonalTitle => 'Personal info';

  @override
  String get registerPersonalSubtitle => 'Helps us personalize your insights.';

  @override
  String get age => 'Age';

  @override
  String get ageHint => 'Enter the age';

  @override
  String get yearsUnit => 'yrs';

  @override
  String get height => 'Height';

  @override
  String get heightHint => 'Enter the height';

  @override
  String get centimetersUnit => 'cm';

  @override
  String get weight => 'Weight';

  @override
  String get weightHint => 'Enter the weight';

  @override
  String get kilogramsUnit => 'kg';

  @override
  String get gender => 'Gender';

  @override
  String get female => 'Female';

  @override
  String get male => 'Male';

  @override
  String get healthProfileTitle => 'Your health profile';

  @override
  String get healthProfileDescription =>
      'We\'ll calibrate ranges and insights to your body.';

  @override
  String get registerHealthTitle => 'Health info';

  @override
  String get registerHealthSubtitle => 'You can change these later.';

  @override
  String get chronicConditions => 'Chronic conditions';

  @override
  String get selectAnyThatApply => 'Select any that apply';

  @override
  String get conditionDiabetes => 'Diabetes';

  @override
  String get conditionHypertension => 'Hypertension';

  @override
  String get conditionHeartDisease => 'Heart Disease';

  @override
  String get conditionKidneyDisease => 'Kidney Disease';

  @override
  String get conditionThyroidDisorder => 'Thyroid Disorder';

  @override
  String get conditionOther => 'Other';

  @override
  String get healthGoals => 'Health goals';

  @override
  String get healthGoalsSubtitle => 'What do you want to focus on?';

  @override
  String get goalControlBloodSugar => 'Control Blood Sugar';

  @override
  String get goalImproveHeartHealth => 'Improve Heart Health';

  @override
  String get goalMonitorVitalSigns => 'Monitor Vital Signs';

  @override
  String get goalUnderstandMedicalReports => 'Understand Medical Reports';

  @override
  String get addConditionHint => 'Add your condition';

  @override
  String get addConditionTooltip => 'Add condition';

  @override
  String get addGoalHint => 'Add your health goal';

  @override
  String get addGoalTooltip => 'Add goal';

  @override
  String get insightsCardTitle => 'Personalize your insights';

  @override
  String get insightsCardDescription =>
      'We tune AI explanations and alerts to what matters to you.';

  @override
  String get consentTitle => 'Your data, your control';

  @override
  String get consentDescription =>
      'RepoCare securely processes your reports, sensor readings, and AI conversations. Your control and privacy come first.';

  @override
  String get processHealthData => 'Process health data';

  @override
  String get requiredLabel => 'Required';

  @override
  String get processHealthDataDescription =>
      'Required to analyze reports, summarize readings, and generate insights.';

  @override
  String get processHealthDataError =>
      'Please enable Process health data to continue.';

  @override
  String get shareWithCareTeam => 'Share with care team';

  @override
  String get optionalLabel => 'Optional';

  @override
  String get shareWithCareTeamDescription =>
      'Allow future sharing with care providers you choose.';

  @override
  String get readPrivacyPolicy => 'Read full Privacy Policy';

  @override
  String get agreeContinue => 'I agree, continue';

  @override
  String get validationEmailRequired => 'Please enter your email.';

  @override
  String get validationPasswordRequired => 'Please enter your password.';

  @override
  String get validationFullNameRequired => 'Please enter your full name.';

  @override
  String get validationConfirmPasswordRequired =>
      'Please confirm your password.';

  @override
  String get validationInvalidEmail => 'Please enter a valid email address.';

  @override
  String get validationPasswordsDoNotMatch => 'Passwords do not match.';

  @override
  String get authErrorInvalidEmail => 'The email address is not valid.';

  @override
  String get authErrorUserNotFound => 'No account was found for this email.';

  @override
  String get authErrorWrongPassword => 'The password is incorrect.';

  @override
  String get authErrorInvalidCredentials =>
      'The email or password is incorrect.';

  @override
  String get authErrorEmailAlreadyInUse => 'This email is already in use.';

  @override
  String get authErrorWeakPassword =>
      'The password is too weak. Use at least 8 characters.';

  @override
  String get authErrorNetworkRequestFailed =>
      'Unable to connect. Check your internet and try again.';

  @override
  String get authErrorTooManyRequests =>
      'Too many attempts. Please try again later.';

  @override
  String get authErrorDefault => 'Something went wrong. Please try again.';

  @override
  String get forgotPasswordTitle => 'Reset your password';

  @override
  String get forgotPasswordSubtitle => 'We\'ll email you a reset link.';

  @override
  String get forgotPasswordSend => 'Send link';

  @override
  String get forgotPasswordSuccessTitle => 'Check your email';

  @override
  String forgotPasswordSuccessBody(String email) {
    return 'We sent a reset link to $email';
  }

  @override
  String get done => 'Done';

  @override
  String get privacyPolicy => 'Privacy policy';

  @override
  String get privacyPolicyUnavailable => 'Unable to open the privacy policy';

  @override
  String get emailAddressCopied => 'Email address copied';

  @override
  String get showPasswordTooltip => 'Show password';

  @override
  String get hidePasswordTooltip => 'Hide password';

  @override
  String get validationAgeRequired => 'Please enter your age.';

  @override
  String get validationAgeInvalid => 'Please enter a valid age.';

  @override
  String get validationHeightRequired => 'Please enter your height.';

  @override
  String get validationHeightInvalid => 'Please enter a valid height.';

  @override
  String get validationWeightRequired => 'Please enter your weight.';

  @override
  String get validationWeightInvalid => 'Please enter a valid weight.';

  @override
  String get registrationDraftIncomplete =>
      'Some registration details are missing. Please review the previous steps.';

  @override
  String get registrationNotCompleted =>
      'Registration could not be completed. Please try again.';

  @override
  String get completeRegistrationFailed =>
      'Unable to finish registration. Please try again.';

  @override
  String get checkingAccountStatus => 'Checking your account...';

  @override
  String get authStartupFailed =>
      'We are preparing your account. Please try again.';

  @override
  String get retryButton => 'Retry';

  @override
  String get aiShortLabel => 'AI';

  @override
  String get home => 'Home';

  @override
  String get reports => 'Reports';

  @override
  String get ask => 'Ask';

  @override
  String get devices => 'Devices';

  @override
  String get profile => 'Profile';

  @override
  String get editProfile => 'Edit profile';

  @override
  String get saveChanges => 'Save changes';

  @override
  String get cancel => 'Cancel';

  @override
  String get basicInformation => 'Basic information';

  @override
  String get personalDetails => 'Personal details';

  @override
  String get bodyMetrics => 'Body metrics';

  @override
  String get healthDetails => 'Health details';

  @override
  String get allergiesAndMedications => 'Allergies & medications';

  @override
  String get profileHealthProfile => 'Health profile';

  @override
  String get conditionsAndGoals => 'Conditions & goals';

  @override
  String get allergies => 'Allergies';

  @override
  String get medications => 'Medications';

  @override
  String get add => 'Add';

  @override
  String get remove => 'Remove';

  @override
  String get enterValue => 'Enter value';

  @override
  String get profileUpdatedSuccessfully => 'Profile updated successfully';

  @override
  String get unableToUpdateProfile => 'Unable to update profile';

  @override
  String get fullNameRequired => 'Full name is required';

  @override
  String get enterValidAge => 'Enter a valid age';

  @override
  String get selectGender => 'Select a gender';

  @override
  String get enterValidHeight => 'Enter a valid height';

  @override
  String get enterValidWeight => 'Enter a valid weight';

  @override
  String get discardChanges => 'Discard changes?';

  @override
  String get youHaveUnsavedChanges => 'You have unsaved changes';

  @override
  String get stay => 'Stay';

  @override
  String get discard => 'Discard';

  @override
  String get editProfileInfoNote =>
      'This information helps RepoCare read your reports in context. It is stored on your account only.';

  @override
  String get noChronicConditionsAdded => 'No chronic conditions added';

  @override
  String get noHealthGoalsAdded => 'No health goals added';

  @override
  String get noAllergiesAdded => 'No allergies added';

  @override
  String get noMedicationsAdded => 'No medications added';

  @override
  String get completeYourHealthProfile => 'Complete your health profile';

  @override
  String get addAllergiesAndMedicationsWhenAvailable =>
      'Add allergies and medications when available.';

  @override
  String get settings => 'Settings';

  @override
  String get privacyAndConsent => 'Privacy & consent';

  @override
  String get notificationsAndAlerts => 'Notifications & alerts';

  @override
  String get language => 'Language';

  @override
  String get languageEnglish => 'English';

  @override
  String get languageArabic => 'العربية';

  @override
  String get languageSystem => 'Auto';

  @override
  String get languageSystemHint => 'Follows your device';

  @override
  String get signOut => 'Sign out';

  @override
  String get unableToLoadProfile => 'Unable to load profile';

  @override
  String get notProvided => 'Not provided';

  @override
  String yearsOld(int age) {
    return '$age years old';
  }

  @override
  String get profileNone => 'None';

  @override
  String get profileLanguageHint => 'Changes the whole app language';

  @override
  String get editProfileEmailLocked => 'Your email can\'t be changed here';

  @override
  String get goodMorning => 'Good morning';

  @override
  String get goodAfternoon => 'Good afternoon';

  @override
  String get goodEvening => 'Good evening';

  @override
  String get healthScore => 'Health score';

  @override
  String get notEnoughDataYet => 'Not enough data yet';

  @override
  String get uploadReportOrConnectDevice =>
      'Upload a report or connect a device to build your health summary.';

  @override
  String get latestReadings => 'Latest readings';

  @override
  String get noConnectedReadingsYet => 'No connected readings yet';

  @override
  String get connectDeviceToSeeLatestVitals =>
      'Connect a device to see your latest vitals here.';

  @override
  String get connectMoreDevices => 'Connect more devices';

  @override
  String get connectDevice => 'Connect device';

  @override
  String get quickActions => 'Quick actions';

  @override
  String get uploadReport => 'Upload report';

  @override
  String get uploadReportButton => 'Upload report';

  @override
  String get choosePdfOrImage => 'Choose PDF or image';

  @override
  String get supportedReportFileTypes => 'PDF · JPG · JPEG · PNG';

  @override
  String get pdf => 'PDF';

  @override
  String get image => 'Image';

  @override
  String get uploadMedicalReportToSeeHere =>
      'Upload a medical report to see it here.';

  @override
  String get askRepoCare => 'Ask RepoCare';

  @override
  String get mealAnalysis => 'Meal analysis';

  @override
  String get topInsights => 'Top insights';

  @override
  String get viewAll => 'View all';

  @override
  String get latestReport => 'Latest report';

  @override
  String get allReports => 'All reports';

  @override
  String get noReportsYet => 'No reports yet';

  @override
  String get uploadMedicalReportToSeeInsights =>
      'Upload a medical report to see insights here.';

  @override
  String get comingSoon => 'Coming soon';

  @override
  String get retry => 'Retry';

  @override
  String get completed => 'Completed';

  @override
  String get processing => 'Processing';

  @override
  String get failed => 'Failed';

  @override
  String get unsupported => 'Unsupported';

  @override
  String get completeBloodCount => 'Complete Blood Count';

  @override
  String get liverFunction => 'Liver Function';

  @override
  String get kidneyFunction => 'Kidney Function';

  @override
  String get lipidProfile => 'Lipid Profile';

  @override
  String get bloodGlucose => 'Blood Glucose';

  @override
  String get mixedReport => 'Mixed Report';

  @override
  String get mixedMultipleTests => 'Mixed / Multiple Tests';

  @override
  String get reportType => 'Report type';

  @override
  String get chooseClosestReportType =>
      'Choose the closest type. RepoCare will detect the actual report contents during processing.';

  @override
  String get reportDate => 'Report date';

  @override
  String get reportDateHelper => 'The date the test was performed or issued.';

  @override
  String get selectDate => 'Select date';

  @override
  String get reportName => 'Report name';

  @override
  String get reportNameHint => 'e.g. Annual Lab Report';

  @override
  String get chooseFile => 'Choose a file';

  @override
  String get changeFile => 'Change file';

  @override
  String get removeFile => 'Remove file';

  @override
  String get reportUploadPrivacyNote =>
      'Your report is securely processed to extract supported health information.';

  @override
  String get reportUploadedSuccessfully => 'Report uploaded successfully.';

  @override
  String get processingHasStarted => 'Processing has started.';

  @override
  String get reportUploadedSuccessfullyProcessingStarted =>
      'Report uploaded successfully. Processing has started.';

  @override
  String get unableToUploadReport => 'Unable to upload report.';

  @override
  String get unableToUploadReportTryAgain =>
      'Unable to upload report. Try again.';

  @override
  String get pleaseSelectSupportedFile => 'Please select a supported file.';

  @override
  String get pleaseSelectPdfJpgJpegPngFile =>
      'Please select a PDF, JPG, JPEG, or PNG file.';

  @override
  String get pleaseSelectReportType => 'Please select a report type.';

  @override
  String get pleaseSelectReportDate => 'Please select a report date.';

  @override
  String get futureDatesNotAllowed => 'Future dates are not allowed.';

  @override
  String get fileTooLarge => 'The selected file is too large.';

  @override
  String get unableToLoadReports => 'Unable to load reports.';

  @override
  String get reportResults => 'Report results';

  @override
  String get reportDetails => 'Report details';

  @override
  String get detectedPanels => 'Detected panels';

  @override
  String get biomarkerResults => 'Biomarker results';

  @override
  String get value => 'Value';

  @override
  String get referenceRange => 'Reference range';

  @override
  String get normal => 'Normal';

  @override
  String get high => 'High';

  @override
  String get low => 'Low';

  @override
  String get notAvailable => 'Not available';

  @override
  String get referenceNotAvailable => 'Reference not available';

  @override
  String get processingYourReport => 'Processing your report';

  @override
  String get yourReportIsStillBeingProcessed =>
      'Your report is still being processed.';

  @override
  String get unableToLoadReport => 'Unable to load report';

  @override
  String get insights => 'Insights';

  @override
  String get insightsUnavailableYet => 'Insights are not available yet.';

  @override
  String get recommendedFollowUp => 'Recommended follow-up';

  @override
  String get askRepoCareAi => 'Ask RepoCare AI';

  @override
  String get biomarkerDetails => 'Biomarker details';

  @override
  String get biomarkerNotFound => 'Biomarker not found';

  @override
  String get reference => 'Reference';

  @override
  String get lastTest => 'Last test';

  @override
  String get whyThisMatters => 'Why this matters';

  @override
  String get askAboutThis => 'Ask about this';

  @override
  String get noAdditionalBiomarkerInfo =>
      'No additional information is available for this biomarker right now.';

  @override
  String get unsupportedReportDescription =>
      'This report does not contain a currently supported laboratory panel.';

  @override
  String get reportProcessingFailed => 'Report processing failed';

  @override
  String get retryProcessing => 'Retry processing';

  @override
  String get retrying => 'Retrying';

  @override
  String get unableToRetryReport => 'Unable to retry report';

  @override
  String get deleteReport => 'Delete report';

  @override
  String get deleteReportQuestion => 'Delete report?';

  @override
  String get deleteReportConfirmation =>
      'This report and its related data will be permanently deleted. This action cannot be undone.';

  @override
  String get delete => 'Delete';

  @override
  String get deleting => 'Deleting';

  @override
  String get reportDeletedSuccessfully => 'Report deleted successfully.';

  @override
  String get unableToDeleteReport => 'Unable to delete report';

  @override
  String get viewOriginalReport => 'View original report';

  @override
  String get originalReport => 'Original report';

  @override
  String get unableToLoadOriginalReport => 'Unable to load original report';

  @override
  String get unsupportedFileType => 'Unsupported file type';

  @override
  String get fileNotFound => 'File not found';

  @override
  String get tryAgain => 'Try again.';

  @override
  String get unableToLoadDashboard => 'Unable to load dashboard';

  @override
  String get unableToLoadLatestReadings => 'Unable to load latest readings';

  @override
  String get glucose => 'Glucose';

  @override
  String get spo2 => 'SpO₂';

  @override
  String get stressLevel => 'Stress';

  @override
  String get heartRateDashboard => 'Heart Rate';

  @override
  String get latestSummary => 'Latest summary';

  @override
  String get noInsightsYet => 'No insights yet';

  @override
  String get dashboardFallbackName => 'there';

  @override
  String get reportActionSubtitle => 'report';

  @override
  String get analysisActionSubtitle => 'analysis';

  @override
  String get alerts => 'Alerts';

  @override
  String get noAlertsYet => 'No alerts yet';

  @override
  String get youAreAllCaughtUp => 'You\'re all caught up.';

  @override
  String get unableToLoadAlerts => 'Unable to load alerts';

  @override
  String get dismiss => 'Dismiss';

  @override
  String get medium => 'Medium';

  @override
  String get unread => 'Unread';

  @override
  String get read => 'Read';

  @override
  String get viewReport => 'View report';

  @override
  String get dismissed => 'Dismissed';

  @override
  String get unknown => 'Unknown';

  @override
  String get alertActions => 'Alert actions';

  @override
  String get dismissAlertQuestion => 'Dismiss alert?';

  @override
  String get dismissAlertConfirmation =>
      'This alert will no longer appear in your alerts list.';

  @override
  String get unableToUpdateAlert => 'Unable to update alert. Try again.';

  @override
  String get trends => 'Trends';

  @override
  String get dashboardHealthTrends => 'Health Trends';

  @override
  String get dashboardTrendsViewAll => 'View All';

  @override
  String get dashboardTrendsEmptyTitle => 'No trends available yet.';

  @override
  String get dashboardTrendsEmptyExplanation =>
      'Trends appear when multiple reports contain comparable results for the same biomarker.';

  @override
  String get trendViewTrends => 'View Trends';

  @override
  String get trendStable => 'Stable';

  @override
  String get trendFluctuating => 'Fluctuating';

  @override
  String get trendNoTrendsYet => 'No trends yet';

  @override
  String get trendEmptyExplanation =>
      'Trends appear after repeated usable readings or reports over time. One report may not be enough.';

  @override
  String get trendUnableToLoad => 'Unable to load trends';

  @override
  String get trendNoLongerAvailable => 'Trend no longer available';

  @override
  String get trendTapChartPoint => 'Tap a point to see its date and value.';

  @override
  String get trendHistory => 'History';

  @override
  String get heartHealthScore => 'Health Score';

  @override
  String get heartScoreDisclaimer =>
      'This estimate uses supported available factors. It is not a complete medical assessment or diagnosis and does not replace professional medical advice.';

  @override
  String get heartScoreViewDetails => 'View Details';

  @override
  String get heartScoreBreakdown => 'Score breakdown';

  @override
  String get heartStatusGood => 'No attention flagged';

  @override
  String get heartStatusAttention => 'Needs attention';

  @override
  String get heartStatusIncomplete => 'Insufficient status data';

  @override
  String get heartStatusUnknown => 'Status unavailable';

  @override
  String get heartScoreBmi => 'BMI';

  @override
  String get heartScoreLipids => 'Blood Lipids';

  @override
  String get heartScoreGlucose => 'Blood Glucose';

  @override
  String get heartScoreUsed => 'Included';

  @override
  String get heartScoreComponentUnavailable => 'Unavailable';

  @override
  String get heartScoreReasonAge => 'Available for adults aged 20 and over.';

  @override
  String get heartScoreReasonProfile =>
      'Profile information needed for this factor.';

  @override
  String get heartScoreReasonBmi =>
      'The current BMI range is not used in this score.';

  @override
  String get heartScoreReasonRecent =>
      'No recent usable result is available for this factor.';

  @override
  String get heartScoreReasonScorable =>
      'The latest result cannot be used for this score.';

  @override
  String get heartScoreReasonUnknown =>
      'This factor is unavailable for the score.';

  @override
  String get heartScoreAttentionItems => 'Items needing attention';

  @override
  String get heartScoreReportAttention => 'Report results needing attention';

  @override
  String get heartScoreEvidenceUnavailable => 'Evidence details unavailable';

  @override
  String get heartScoreLatestSummary => 'Latest summary';

  @override
  String get heartScoreMissingInformation => 'Missing information';

  @override
  String get heartScoreViewProfile => 'View profile';

  @override
  String get heartScoreError => 'Unable to load Health Score';

  @override
  String get devicesHealthSources => 'Health data sources';

  @override
  String get devicesHealthSourcesSubtitle =>
      'Connect a source to bring its readings into RepoCare.';

  @override
  String get devicesInformationalNotice =>
      'Device readings are informational and do not replace medical advice.';

  @override
  String get devicesSubtitle =>
      'Connect your health data sources so their readings appear in RepoCare';

  @override
  String devicesConnectedCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count connected',
      one: '1 connected',
    );
    return '$_temp0';
  }

  @override
  String deviceStatusLineConnected(String time) {
    return 'Connected · last synced $time';
  }

  @override
  String get deviceStatusLineNotSynced => 'Connected · not synced yet';

  @override
  String get deviceStatusLineReconnect => 'Needs reconnecting';

  @override
  String get deviceStatusLineDisconnected =>
      'Disconnected · reconnect to sync again';

  @override
  String get deviceProvidesGoogleHealth => 'Heart rate, sleep, steps…';

  @override
  String get deviceProvidesRepoCareBand => 'Heart rate, SpO₂, temperature';

  @override
  String get deviceProvidesMedtronic => 'Glucose readings';

  @override
  String get deviceBandComingSoonLine => 'Pairing arrives in a future update';

  @override
  String get unableToLoadDevices => 'Unable to load device status.';

  @override
  String get googleHealthTitle => 'Google Health';

  @override
  String get googleHealthSubtitle => 'Fitbit';

  @override
  String get googleHealthDescription =>
      'Sync supported health data from your Fitbit account.';

  @override
  String get repoCareBandTitle => 'RepoCare Band';

  @override
  String get repoCareBandSubtitle => 'Bluetooth';

  @override
  String get repoCareBandDescription =>
      'Connect the RepoCare wearable to see heart rate, an SpO₂ estimate, wrist skin temperature and a stress estimate.';

  @override
  String get medtronicTitle => 'Medtronic';

  @override
  String get medtronicSubtitle => 'Glucose monitoring';

  @override
  String get medtronicDescription =>
      'Link your Medtronic account to view glucose readings.';

  @override
  String get deviceStatusNotConnected => 'Not connected';

  @override
  String get deviceStatusConnected => 'Connected';

  @override
  String get deviceStatusSynced => 'Synced';

  @override
  String get deviceStatusDisconnected => 'Disconnected';

  @override
  String get deviceStatusLowBattery => 'Low battery';

  @override
  String get deviceStatusUnknown => 'Status unknown';

  @override
  String get deviceStatusUnavailable => 'Status unavailable';

  @override
  String deviceLastSynced(String dateTime) {
    return 'Last synced $dateTime';
  }

  @override
  String deviceBatteryLevel(int level) {
    return 'Battery $level%';
  }

  @override
  String get deviceStatusChecking => 'Checking status…';

  @override
  String get deviceDetailsProvides => 'What it provides';

  @override
  String get deviceDetailsHowItWorks => 'How it works';

  @override
  String get deviceConnectionNotAvailableYet =>
      'Connecting this source will be available in an upcoming update.';

  @override
  String get deviceDataSteps => 'Steps';

  @override
  String get deviceDataSleep => 'Sleep';

  @override
  String get deviceDataHeartRateVariability => 'Heart Rate Variability';

  @override
  String get deviceDataWristTemperature => 'Wrist Temperature';

  @override
  String get googleHealthAvailabilityNote =>
      'Available data depends on your Fitbit device and Google account.';

  @override
  String get googleHealthStep1 => 'Sign in with your Google account.';

  @override
  String get googleHealthStep2 =>
      'Choose which health data to share with RepoCare.';

  @override
  String get googleHealthStep3 =>
      'RepoCare syncs only the data you choose to share.';

  @override
  String get googleHealthConnect => 'Connect Google Health';

  @override
  String get repoCareBandStep1 =>
      'Charge the band and turn on Bluetooth on your phone.';

  @override
  String get repoCareBandStep2 =>
      'Tap Connect Band and allow Bluetooth access. No pairing in Settings is needed.';

  @override
  String get repoCareBandStep3 =>
      'For heart rate and SpO₂, rest a fingertip lightly on the sensor and keep still.';

  @override
  String get repoCareBandPair => 'Connect Band';

  @override
  String get medtronicStep1 => 'Sign in to your Medtronic account.';

  @override
  String get medtronicStep2 => 'Allow RepoCare to read your glucose data.';

  @override
  String get medtronicStep3 => 'Your glucose readings appear in RepoCare.';

  @override
  String get medtronicLink => 'Link Medtronic account';

  @override
  String get medtronicGlucoseNotice =>
      'Glucose readings are informational and must not be used for insulin dosing decisions.';

  @override
  String get deviceStatusReconnectRequired => 'Reconnect required';

  @override
  String get googleHealthAccountTitle => 'Google Health account';

  @override
  String googleHealthConnectedSince(String date) {
    return 'Connected since $date';
  }

  @override
  String get googleHealthSharedWithRepoCare => 'Shared with RepoCare';

  @override
  String get googleHealthScopeActivity => 'Activity & fitness';

  @override
  String get googleHealthScopeHealthMetrics => 'Health metrics';

  @override
  String get googleHealthScopeSleep => 'Sleep';

  @override
  String get googleHealthProvenanceNote =>
      'Data comes from your Fitbit through Google Health. Manual entries are labeled.';

  @override
  String get googleHealthSyncTitle => 'Sync';

  @override
  String get googleHealthNeverSynced => 'Not synced yet';

  @override
  String get googleHealthSyncUpToDate => 'Up to date';

  @override
  String get googleHealthSyncPartial => 'Partly synced';

  @override
  String get googleHealthSyncPartialHint =>
      'Some data is still being synced. Sync again to continue.';

  @override
  String get googleHealthSyncNow => 'Sync now';

  @override
  String get googleHealthSyncDone => 'Sync complete.';

  @override
  String get googleHealthSyncDonePartial =>
      'Part of your data was synced. Sync again in a minute to continue.';

  @override
  String get googleHealthSyncSkipped => 'Already up to date.';

  @override
  String googleHealthSyncThrottled(int seconds) {
    return 'Please wait $seconds seconds before syncing again.';
  }

  @override
  String get googleHealthSyncThrottledShort =>
      'Please wait a moment before syncing again.';

  @override
  String get googleHealthSyncInProgress =>
      'A sync is already running. Try again shortly.';

  @override
  String get googleHealthSyncProviderUnavailable =>
      'Google Health is temporarily unavailable. Please try again later.';

  @override
  String get googleHealthSyncNetworkError =>
      'Couldn\'t reach RepoCare. Check your connection and try again.';

  @override
  String get googleHealthSyncFailed => 'Sync failed. Please try again.';

  @override
  String get googleHealthReconnectNotice =>
      'Google Health access has expired or was removed. Reconnect to continue syncing.';

  @override
  String get googleHealthYourData => 'Your health data';

  @override
  String get googleHealthNoDataYet =>
      'No health data has been synced yet. Tap Sync now to bring in your Fitbit data.';

  @override
  String get googleHealthOtherData => 'Other data types';

  @override
  String get googleHealthValueUnavailable => 'Couldn\'t load the latest value';

  @override
  String get googleHealthNoRecentValue => 'No recent value. Sync to update.';

  @override
  String get googleHealthAvailabilityNoData => 'No data yet';

  @override
  String get googleHealthAvailabilityUnknown => 'Not synced yet';

  @override
  String get googleHealthAvailabilityNotGranted => 'Not shared';

  @override
  String get googleHealthAvailabilityUnsupported => 'Not supported';

  @override
  String get googleHealthAvailabilityError => 'Sync error';

  @override
  String get healthOriginWearable => 'Wearable';

  @override
  String get healthOriginManual => 'Manual entry';

  @override
  String get healthOriginPhone => 'Phone';

  @override
  String get healthOriginGoogleHealth => 'Google Health';

  @override
  String get googleHealthToday => 'Today';

  @override
  String get googleHealthYesterday => 'Yesterday';

  @override
  String googleHealthDayAtTime(String day, String time) {
    return '$day, $time';
  }

  @override
  String get googleHealthHourlyAverage => 'Hourly average';

  @override
  String googleHealthDuration(int hours, int minutes) {
    return '$hours h $minutes min';
  }

  @override
  String googleHealthDurationMinutes(int minutes) {
    return '$minutes min';
  }

  @override
  String get googleHealthMetricSteps => 'Steps';

  @override
  String get googleHealthMetricDistance => 'Distance';

  @override
  String get googleHealthMetricActiveZoneMinutes => 'Active Zone Minutes';

  @override
  String get googleHealthMetricActiveMinutes => 'Active minutes';

  @override
  String get googleHealthMetricTotalCalories => 'Calories burned';

  @override
  String get googleHealthMetricActiveCalories => 'Active calories';

  @override
  String get googleHealthMetricFloors => 'Floors';

  @override
  String get googleHealthMetricElevationGain => 'Elevation gain';

  @override
  String get googleHealthMetricExercise => 'Exercise';

  @override
  String get googleHealthMetricHeartRate => 'Heart rate';

  @override
  String get googleHealthMetricRestingHeartRate => 'Resting heart rate';

  @override
  String get googleHealthMetricHrv => 'Heart rate variability';

  @override
  String get googleHealthMetricSpo2 => 'Blood oxygen (SpO₂)';

  @override
  String get googleHealthMetricRespiratoryRate => 'Breathing rate';

  @override
  String get googleHealthMetricVo2Max => 'Cardio fitness (VO₂ max)';

  @override
  String get googleHealthMetricSleep => 'Sleep';

  @override
  String get googleHealthMetricSleepTemperature => 'Nightly temperature';

  @override
  String get googleHealthMetricWeight => 'Weight';

  @override
  String get googleHealthMetricBodyFat => 'Body fat';

  @override
  String get googleHealthMetricHeight => 'Height';

  @override
  String get googleHealthMetricCoreTemperature => 'Body temperature';

  @override
  String get googleHealthMetricGlucose => 'Blood glucose';

  @override
  String get unitSteps => 'steps';

  @override
  String get unitKilometers => 'km';

  @override
  String get unitMinutes => 'min';

  @override
  String get unitKilocalories => 'kcal';

  @override
  String get unitFloors => 'floors';

  @override
  String get unitMeters => 'm';

  @override
  String get unitMilliseconds => 'ms';

  @override
  String get unitPercent => '%';

  @override
  String get unitBreathsPerMinute => 'breaths/min';

  @override
  String get unitCelsius => '°C';

  @override
  String get unitVo2Max => 'ml/kg/min';

  @override
  String get unitKilograms => 'kg';

  @override
  String get unitCentimeters => 'cm';

  @override
  String get googleHealthConnectingHint =>
      'Finish connecting in your browser, then return to RepoCare.';

  @override
  String get googleHealthNoticeConnected => 'Google Health connected.';

  @override
  String get googleHealthNoticeDenied =>
      'Authorization was cancelled. You can connect at any time.';

  @override
  String get googleHealthNoticeAccountNotLinked =>
      'This Google account isn\'t set up for Google Health yet. Set up your Fitbit in the Fitbit app, then try again.';

  @override
  String get googleHealthNoticeAlreadyLinked =>
      'This Google Health account is already connected to another RepoCare account.';

  @override
  String get googleHealthNoticeInsufficientScope =>
      'No health data was shared. Connect again and allow access to your health data.';

  @override
  String get googleHealthNoticeInvalidState =>
      'The connection request expired. Please try again.';

  @override
  String get googleHealthNoticeConnectFailed =>
      'Couldn\'t connect Google Health. Please try again.';

  @override
  String get googleHealthNoticeBrowserUnavailable =>
      'Couldn\'t open the browser. Please try again.';

  @override
  String get googleHealthNoticeSessionExpired =>
      'Your session has expired. Sign out and sign in again, then try again.';

  @override
  String get googleHealthNoticeDisconnected =>
      'Google Health disconnected. Your synced data was kept in RepoCare.';

  @override
  String get googleHealthNoticeDisconnectFailed =>
      'Couldn\'t disconnect Google Health. Please try again.';

  @override
  String get googleHealthDisconnect => 'Disconnect';

  @override
  String get googleHealthDisconnectTitle => 'Disconnect Google Health?';

  @override
  String get googleHealthDisconnectMessage =>
      'RepoCare will stop syncing and remove its access to your Google Health data. Health data already synced stays in RepoCare.';

  @override
  String get googleHealthReconnect => 'Reconnect Google Health';

  @override
  String get chatSubtitle => 'Your health data and trusted medical knowledge';

  @override
  String get chatNew => 'New chat';

  @override
  String get chatHistory => 'Chat history';

  @override
  String get chatHistorySubtitle => 'Your previous conversations with RepoCare';

  @override
  String chatConversationCount(int count) {
    final intl.NumberFormat countNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String countString = countNumberFormat.format(count);

    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$countString conversations',
      one: '1 conversation',
      zero: 'No conversations',
    );
    return '$_temp0';
  }

  @override
  String chatTimestampToday(String time) {
    return 'Today, $time';
  }

  @override
  String chatTimestampYesterday(String time) {
    return 'Yesterday, $time';
  }

  @override
  String get chatDelete => 'Delete conversation';

  @override
  String get chatConfirmDelete => 'Delete this conversation permanently?';

  @override
  String get chatDeleteFailed => 'Could not delete the conversation.';

  @override
  String get chatSend => 'Send';

  @override
  String get chatTyping => 'RepoCare is preparing a response...';

  @override
  String get chatPlaceholder => 'Ask about your health data...';

  @override
  String get chatEmpty => 'What would you like to ask?';

  @override
  String get chatNoHistory => 'No previous conversations yet.';

  @override
  String get chatHistoryError => 'Could not load conversations.';

  @override
  String get chatUntitled => 'New chat';

  @override
  String get chatSources => 'Sources from your data';

  @override
  String get chatSuggested => 'Try asking';

  @override
  String get chatSuggestionReport => 'Explain my latest report';

  @override
  String get chatSuggestionScore => 'What does my Health Score mean?';

  @override
  String get chatCharacters => 'Characters';

  @override
  String get chatCheckStatus => 'Check conversation status';

  @override
  String get chatAuthError => 'Your session expired. Please sign in again.';

  @override
  String get chatMissing => 'This conversation is no longer available.';

  @override
  String get chatValidation => 'Please review your question and try again.';

  @override
  String get chatCapacity => 'This conversation is full. Start a new chat.';

  @override
  String get chatGenerationError =>
      'RepoCare could not generate a response. Please try again.';

  @override
  String get chatTimeout =>
      'The response is taking longer than expected. Check the conversation before trying again.';

  @override
  String get chatNetworkError =>
      'Connection lost. Check the conversation before trying again.';

  @override
  String get chatUnknownError =>
      'Something went wrong. Your question is saved here for recovery.';

  @override
  String get chatDisclaimer =>
      'Educational information only. For medical advice, consult a clinician.';

  @override
  String chatBiomarkerHighQuestion(String biomarker) {
    return 'What does my high $biomarker result mean?';
  }

  @override
  String chatBiomarkerLowQuestion(String biomarker) {
    return 'What does my low $biomarker result mean?';
  }

  @override
  String chatBiomarkerResultQuestion(String biomarker) {
    return 'What does my $biomarker result mean?';
  }

  @override
  String get chatReportQuestion =>
      'Please explain the insights in this medical report in more detail.';

  @override
  String chatGreeting(String name) {
    return 'Hi $name,\nhow can I help you today?';
  }

  @override
  String get chatGreetingNoName => 'Hi there,\nhow can I help you today?';

  @override
  String get chatCapabilityReports => 'Your reports';

  @override
  String get chatCapabilityReadings => 'Your readings';

  @override
  String get chatCapabilitySources => 'Trusted sources';

  @override
  String get chatSuggestionMeal => 'What do you think of my last meal?';

  @override
  String get chatSuggestionHeartRate => 'How have my heart rate readings been?';

  @override
  String chatReportName(String name) {
    return 'Report $name';
  }

  @override
  String get chatHintReportGeneric => 'Your uploaded reports';

  @override
  String chatHintScore(int score) {
    final intl.NumberFormat scoreNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String scoreString = scoreNumberFormat.format(score);

    return 'Heart health · $scoreString of 100';
  }

  @override
  String get chatHintScoreGeneric => 'Heart health';

  @override
  String chatHintMeal(int calories) {
    final intl.NumberFormat caloriesNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String caloriesString = caloriesNumberFormat.format(calories);

    return 'Last meal ≈ $caloriesString kcal';
  }

  @override
  String get chatHintMealGeneric => 'From your meal analyses';

  @override
  String get chatHintHeartRate => 'From your wearable readings';

  @override
  String chatContextBasedOn(String label) {
    return 'Based on $label';
  }

  @override
  String chatContextBasedOnReport(String name) {
    return 'Based on report $name';
  }

  @override
  String get chatContextReportGeneric => 'Based on your report';

  @override
  String get chatCopyReply => 'Copy reply';

  @override
  String get chatReplyCopied => 'Reply copied';

  @override
  String get chatFollowUpSimpler => 'Explain it more simply';

  @override
  String get chatFollowUpDoctor => 'What should I ask my doctor?';

  @override
  String get chatHistoryToday => 'Today';

  @override
  String get chatHistoryYesterday => 'Yesterday';

  @override
  String get chatHistoryPrevious7Days => 'Previous 7 days';

  @override
  String get chatStartChat => 'Start a chat';

  @override
  String get medtronicReconnect => 'Reconnect Medtronic';

  @override
  String get medtronicUsernameTitle => 'Connect your Medtronic account';

  @override
  String get medtronicUsernameLabel => 'CareLink username';

  @override
  String get medtronicUsernameHint =>
      'Enter the username you use for Medtronic CareLink.';

  @override
  String get medtronicPasswordNote =>
      'RepoCare never asks for your Medtronic password. You sign in on Medtronic\'s own page.';

  @override
  String get medtronicUsernameInvalid => 'Enter your CareLink username.';

  @override
  String get medtronicContinue => 'Continue';

  @override
  String get medtronicSignInStarted =>
      'Medtronic\'s sign-in page is open. RepoCare shows Medtronic as connected only after the connection is confirmed.';

  @override
  String get medtronicConnectingHint =>
      'Finish signing in on Medtronic\'s page. RepoCare comes back here by itself once the connection is confirmed. If it doesn\'t, close the Medtronic page to return.';

  @override
  String get medtronicConnectedNotice => 'Medtronic is connected.';

  @override
  String get medtronicConnectFailed =>
      'The Medtronic sign-in could not be started. Please try again.';

  @override
  String get medtronicBrowserUnavailable =>
      'The browser could not be opened. Please try again.';

  @override
  String get medtronicSessionExpired =>
      'Your RepoCare session has expired. Please sign in again.';

  @override
  String get medtronicNetworkError =>
      'Could not reach RepoCare. Check your connection and try again.';

  @override
  String get medtronicDisconnectedNotice =>
      'Medtronic is disconnected. Your stored readings are kept.';

  @override
  String get medtronicDisconnectFailed =>
      'Medtronic could not be disconnected. Please try again.';

  @override
  String get medtronicNotAvailable =>
      'Medtronic is not available on this server yet.';

  @override
  String get medtronicReconnectNotice =>
      'Medtronic needs you to sign in again. New readings are not synced until you reconnect. Your stored readings are kept.';

  @override
  String get medtronicDisconnectedBanner =>
      'Medtronic is disconnected. New readings are not synced. Your stored readings are still shown.';

  @override
  String get medtronicLatestTitle => 'Latest glucose';

  @override
  String medtronicMeasuredAt(String time) {
    return 'Measured $time';
  }

  @override
  String relativeMinutesAgo(int minutes) {
    String _temp0 = intl.Intl.pluralLogic(
      minutes,
      locale: localeName,
      other: '$minutes minutes ago',
      one: '1 minute ago',
      zero: 'Just now',
    );
    return '$_temp0';
  }

  @override
  String relativeHoursAgo(int hours) {
    String _temp0 = intl.Intl.pluralLogic(
      hours,
      locale: localeName,
      other: '$hours hours ago',
      one: '1 hour ago',
    );
    return '$_temp0';
  }

  @override
  String get medtronicStale => 'Not current';

  @override
  String get medtronicStaleHint =>
      'This reading is more than 15 minutes old. It may not reflect your current glucose.';

  @override
  String get medtronicNoReading => 'No glucose reading in the last 7 days.';

  @override
  String get medtronicReadingUnavailable =>
      'The latest reading could not be loaded.';

  @override
  String get medtronicTrendRisingFast => 'Rising quickly';

  @override
  String get medtronicTrendRising => 'Rising';

  @override
  String get medtronicTrendRisingSlowly => 'Rising slowly';

  @override
  String get medtronicTrendSteady => 'Steady';

  @override
  String get medtronicTrendFallingSlowly => 'Falling slowly';

  @override
  String get medtronicTrendFalling => 'Falling';

  @override
  String get medtronicTrendFallingFast => 'Falling quickly';

  @override
  String get medtronicTrendReported => 'Trend reported by Medtronic';

  @override
  String get medtronicHistoryTitle => 'Glucose history';

  @override
  String medtronicPeriodHours(int hours) {
    return '${hours}h';
  }

  @override
  String get medtronicHistoryEmpty => 'No readings in this period.';

  @override
  String get medtronicHistoryError => 'Readings could not be loaded.';

  @override
  String get medtronicRetry => 'Try again';

  @override
  String get medtronicChartGapNote =>
      'A break in the line means no reading was received.';

  @override
  String get medtronicChartRangeNote => 'The shaded band is 70–180 mg/dL.';

  @override
  String medtronicChartSemantics(int count, String from, String to) {
    return 'Glucose chart with $count readings from $from to $to.';
  }

  @override
  String medtronicChartPointSemantics(String value, String time) {
    return '$value at $time';
  }

  @override
  String get medtronicStatsTitle => 'Statistics';

  @override
  String get medtronicStatsMin => 'Lowest';

  @override
  String get medtronicStatsMax => 'Highest';

  @override
  String get medtronicStatsAverage => 'Average';

  @override
  String medtronicStatsBelow(int low) {
    return 'Below $low';
  }

  @override
  String medtronicStatsInRange(int low, int high) {
    return '$low–$high';
  }

  @override
  String medtronicStatsAbove(int high) {
    return 'Above $high';
  }

  @override
  String get medtronicStatsRangeTitle => 'Readings by range (mg/dL)';

  @override
  String get medtronicStatsRangeNote =>
      'Range percentages are estimated from the readings received, not measured over time.';

  @override
  String medtronicStatsCoverage(String percent) {
    return 'Readings received: $percent% of the expected 5-minute readings.';
  }

  @override
  String get medtronicStatsNone => 'No statistics without readings.';

  @override
  String medtronicValueMgDl(String value) {
    return '$value mg/dL';
  }

  @override
  String medtronicPercent(String value) {
    return '$value%';
  }

  @override
  String get medtronicSyncTitle => 'Synchronization';

  @override
  String get medtronicSyncAutomatic =>
      'RepoCare syncs Medtronic automatically, about every 5 minutes, even when the app is closed.';

  @override
  String medtronicLastSync(String time) {
    return 'Last synced $time';
  }

  @override
  String get medtronicNeverSynced => 'Not synced yet';

  @override
  String get medtronicSyncNow => 'Sync now';

  @override
  String get medtronicSyncing => 'Syncing…';

  @override
  String medtronicSyncSuccess(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count new readings stored.',
      one: '1 new reading stored.',
      zero: 'No new readings.',
    );
    return '$_temp0';
  }

  @override
  String get medtronicSyncNoNewData => 'Already up to date.';

  @override
  String get medtronicSyncNoData => 'Medtronic sent no new readings.';

  @override
  String get medtronicSyncUpstreamStale =>
      'Medtronic has no recent data from your device yet.';

  @override
  String medtronicSyncThrottled(int seconds) {
    return 'Synced moments ago. Try again in $seconds s.';
  }

  @override
  String get medtronicSyncThrottledShort =>
      'Synced moments ago. Try again shortly.';

  @override
  String get medtronicSyncInProgress =>
      'A sync is already running. Try again shortly.';

  @override
  String get medtronicSyncSuperseded =>
      'The connection changed during the sync. Please try again.';

  @override
  String get medtronicSyncProviderUnavailable =>
      'Medtronic is temporarily unavailable. Try again later.';

  @override
  String get medtronicSyncFailed =>
      'The sync could not be completed. Try again later.';

  @override
  String get medtronicLastSyncFailed =>
      'The last sync did not complete. RepoCare retries automatically.';

  @override
  String get medtronicAccountTitle => 'Account';

  @override
  String medtronicConnectedSince(String time) {
    return 'Connected since $time';
  }

  @override
  String get medtronicDisconnect => 'Disconnect';

  @override
  String get medtronicDisconnectTitle => 'Disconnect Medtronic?';

  @override
  String get medtronicDisconnectMessage =>
      'RepoCare stops syncing your glucose readings. Your stored readings are kept.';

  @override
  String get medtronicDataNote =>
      'Values are shown as received from Medtronic CareLink. RepoCare does not estimate or fill in missing readings.';

  @override
  String get medtronicAccountChanged =>
      'The signed-in account changed, so nothing was done. Try again.';

  @override
  String get medtronicFirstSyncPending => 'Fetching your first readings…';

  @override
  String get medtronicFirstSyncPendingHint =>
      'RepoCare is getting your readings from Medtronic. This usually takes about a minute.';

  @override
  String get medtronicFirstSyncSlow =>
      'Your first readings are taking longer than usual. Tap Sync now to try again.';

  @override
  String get medtronicFirstSyncManual =>
      'Tap Sync now to fetch your first readings.';

  @override
  String get medtronicSyncManualOnly =>
      'Automatic sync is off. Readings update only when you tap Sync now.';

  @override
  String get medtronicSignInNotCompleted =>
      'The Medtronic sign-in was not completed in time, so nothing changed. You can try again.';

  @override
  String get aboutThisTest => 'About this test';

  @override
  String get whatYourResultMayMean => 'What your result may mean';

  @override
  String get mealExample => 'Example';

  @override
  String get mealPhotoTip =>
      'Photograph your meal from above for better results.';

  @override
  String get mealTakePhoto => 'Take a photo';

  @override
  String get mealChooseLibrary => 'Choose from library';

  @override
  String get mealRecent => 'Recent meals';

  @override
  String get mealNoHistory => 'No meals analyzed yet.';

  @override
  String get mealNoHistoryHint => 'Take a photo to analyze your first meal.';

  @override
  String get mealHistoryError => 'Could not load recent meals.';

  @override
  String get mealChange => 'Change';

  @override
  String get mealPhotoReady => 'Photo ready for analysis';

  @override
  String get mealNameOptional => 'Meal name · Optional';

  @override
  String get mealNameHint => 'e.g. Lunch bowl';

  @override
  String get mealNotesOptional => 'Notes · Optional';

  @override
  String get mealNotesHint => 'Anything to add about this meal';

  @override
  String get mealAnalyze => 'Analyze meal';

  @override
  String get mealAnalyzing => 'Analyzing your meal…';

  @override
  String get mealComplete => 'Analysis complete';

  @override
  String get mealFailed => 'Analysis failed';

  @override
  String get mealFailedHint =>
      'This photo could not be analyzed. You can try a new photo.';

  @override
  String get mealCalories => 'Estimated calories';

  @override
  String get mealUnavailable => 'Unavailable';

  @override
  String get mealEstimateNote => 'An estimate — actual values may vary.';

  @override
  String get mealFoods => 'Detected foods';

  @override
  String get mealNoFoods => 'No foods were identified.';

  @override
  String get mealFoodNote => 'Food identification is approximate.';

  @override
  String get mealNutrition => 'RepoCare\'s nutrition take';

  @override
  String get mealNoSummary => 'No nutrition overview is available.';

  @override
  String get mealDisclaimer =>
      'Nutrition information is estimated and is not medical advice.';

  @override
  String get mealNew => 'New meal';

  @override
  String get mealDone => 'Done';

  @override
  String get mealSavedPhotoUnavailable =>
      'Photos aren’t shown for saved analyses.';

  @override
  String get mealDelete => 'Delete analysis';

  @override
  String get mealDeleteQuestion => 'Delete this analysis?';

  @override
  String get mealDeleteHint =>
      'This saved analysis will be permanently deleted.';

  @override
  String get mealDeleteFailed =>
      'Could not delete the analysis. Please try again.';

  @override
  String get mealNotFound =>
      'This analysis is unavailable or you don\'t have access.';

  @override
  String get mealImageMissing => 'Choose a meal photo first.';

  @override
  String get mealImageEmpty =>
      'The selected photo is empty. Choose another photo.';

  @override
  String get mealImageTooLarge =>
      'The photo is over 5 MB. Choose a smaller photo.';

  @override
  String get mealImageUnsupported => 'Choose a JPEG, PNG, or WebP photo.';

  @override
  String get mealImageUnreadable =>
      'The photo could not be read. Choose another photo.';

  @override
  String get mealPickerError => 'Could not open the camera or photo library.';

  @override
  String get mealUploadError =>
      'Could not analyze this meal. Please try again.';

  @override
  String get mealUploadUncertain =>
      'The connection ended before we could confirm the result. Check recent meals before choosing to try again.';

  @override
  String get mealLoginRequired => 'Sign in to view meal analyses.';

  @override
  String get mealItems => 'items';

  @override
  String get mealAttention => 'Attention';

  @override
  String get mealNotesTitle => 'Meal notes';

  @override
  String get mealNoteSource => 'Source';

  @override
  String get mealCategorySUGARY_DRINK => 'Sugary drink';

  @override
  String get mealCategorySWEETS_DESSERT => 'Sweets and dessert';

  @override
  String get mealCategoryDATES => 'Dates';

  @override
  String get mealCategoryFRIED_FOOD => 'Fried food';

  @override
  String get mealCategoryPROCESSED_MEAT => 'Processed meat';

  @override
  String get mealCategoryRED_MEAT => 'Red meat';

  @override
  String get mealCategoryPOULTRY => 'Poultry';

  @override
  String get mealCategoryFISH_SEAFOOD => 'Fish and seafood';

  @override
  String get mealCategoryEGGS => 'Eggs';

  @override
  String get mealCategoryDAIRY => 'Dairy';

  @override
  String get mealCategoryWHITE_RICE_REFINED_GRAINS =>
      'White rice and refined grains';

  @override
  String get mealCategoryWHOLE_GRAINS => 'Whole grains';

  @override
  String get mealCategoryBREAD => 'Bread';

  @override
  String get mealCategoryLEGUMES => 'Legumes';

  @override
  String get mealCategoryVEGETABLES => 'Vegetables';

  @override
  String get mealCategoryFRUIT => 'Fruit';

  @override
  String get mealCategoryNUTS_SEEDS => 'Nuts and seeds';

  @override
  String get mealCategorySALTY_SNACKS => 'Salty snacks';

  @override
  String get mealCategoryFAST_FOOD => 'Fast food';

  @override
  String get mealCategoryUNSWEETENED_DRINK => 'Unsweetened drink';

  @override
  String get mealCategoryOTHER => 'Other';

  @override
  String get mealRateLimited => 'Analysis limit reached. Try again later.';

  @override
  String mealRetryMinutes(int minutes) {
    return 'Analysis limit reached. Try again in $minutes minutes.';
  }

  @override
  String get mealRetryMinute =>
      'Analysis limit reached. Try again in 1 minute.';

  @override
  String get validationNameTooLong => 'Name must be 100 characters or fewer.';

  @override
  String get validationAgeRange => 'Enter an age from 1 to 120.';

  @override
  String get validationHeightRange => 'Enter a height from 50 to 250 cm.';

  @override
  String get validationWeightRange => 'Enter a weight from 2 to 400 kg.';

  @override
  String get validationListLimit => 'Add no more than 20 items.';

  @override
  String get validationListItem =>
      'Each item must contain 1 to 100 characters.';

  @override
  String get validationListDuplicate => 'This item is already in the list.';

  @override
  String get validationFailed => 'Please correct the highlighted fields.';

  @override
  String get reportNameTooLong =>
      'Report name must be 100 characters or fewer.';

  @override
  String get reportPdfPageGuidance =>
      'PDFs are processed up to 20 pages. Longer files may fail after upload.';

  @override
  String get bodyTemperatureDashboard => 'Wrist temperature';

  @override
  String get scoreOutOf100 => 'of 100';

  @override
  String get designSystemDev => 'Design System (dev)';

  @override
  String get dashboardHeroTitle => 'Heart health';

  @override
  String dashboardHeroFactorCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count factors',
      one: '1 factor',
    );
    return '$_temp0';
  }

  @override
  String dashboardHeroAskLowest(String factor) {
    return '$factor is affecting your score the most. Want to understand why?';
  }

  @override
  String get dashboardHeroAskGeneral =>
      'Want to understand your heart health score?';

  @override
  String dashboardHeroQuestionLowest(String factor) {
    return 'Please explain why $factor is affecting my health score the most.';
  }

  @override
  String get dashboardHeroQuestionGeneral =>
      'Please explain my health score and the factors behind it.';

  @override
  String get dashboardAttentionTitle => 'From your reports · needs attention';

  @override
  String get dashboardAttentionAll => 'All';

  @override
  String get dashboardWhatDoesItMean => 'What does it mean?';

  @override
  String get dashboardAllInRange =>
      'All results in your latest report are within range';

  @override
  String get dashboardUploadTitle => 'Upload a report';

  @override
  String get dashboardUploadSubtitle => 'PDF or photo';

  @override
  String get dashboardMealTitle => 'Snap your meal';

  @override
  String get dashboardMealSubtitle => 'Analyze a meal photo';

  @override
  String dashboardMealLastCalories(String kcal) {
    return 'Last meal ≈ $kcal kcal';
  }

  @override
  String get reportDonutResults => 'results';

  @override
  String reportResultsSummarySemantics(
    int total,
    int normal,
    int high,
    int low,
  ) {
    return '$total results: $normal normal, $high high, $low low';
  }

  @override
  String reportTabOutOfRange(int count) {
    return 'Out of range · $count';
  }

  @override
  String reportTabNormal(int count) {
    return 'Normal · $count';
  }

  @override
  String reportTabAll(int count) {
    return 'All · $count';
  }

  @override
  String get reportWithinRange => 'Within range';

  @override
  String get reportOtherResults => 'Other results';

  @override
  String get reportNoOutOfRangeResults => 'No results are out of range.';

  @override
  String get reportNoNormalResults => 'No results are within range.';

  @override
  String get reportAskAboutReport => 'Ask about this report';

  @override
  String get reportAskAboutResult => 'Ask about this result';

  @override
  String get reportHideExplanation => 'Hide';

  @override
  String get reportWhatDoesItMean => 'What does it mean?';

  @override
  String get reportsSubtitle => 'All your lab reports in one place';

  @override
  String get reportsFilterAll => 'All';

  @override
  String get reportsNoDate => 'No date';

  @override
  String get trendsExplainer =>
      'See how your lab results and wearable readings change with each new report and reading.';

  @override
  String trendsUpdatedAt(String time) {
    return 'Updated $time';
  }

  @override
  String trendsTabLab(int count) {
    return 'Lab tests · $count';
  }

  @override
  String trendsTabWearable(int count) {
    return 'Wearable · $count';
  }

  @override
  String get trendsBiggestChange => 'Biggest change';

  @override
  String trendsAskQuestion(String name) {
    return 'What does my $name trend mean?';
  }

  @override
  String get trendsFromWearable => 'From your wearable';

  @override
  String get trendsLast7Days => 'Last 7 days';

  @override
  String get trendsFromLab => 'From your lab tests';

  @override
  String trendsMarkerCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count markers',
      one: '1 marker',
    );
    return '$_temp0';
  }

  @override
  String trendsShowMore(int count) {
    return 'Show $count more';
  }

  @override
  String get trendsNotEnoughNote =>
      '“Not enough readings” means there are still too few readings, or their dates aren\'t clear. Each new report you upload makes the direction clearer.';

  @override
  String trendReadingCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count readings',
      one: '1 reading',
    );
    return '$_temp0';
  }

  @override
  String get trendTwoReadingsNote => '2 readings · one more needed';

  @override
  String get trendRising => 'Rising';

  @override
  String get trendFalling => 'Falling';

  @override
  String get trendUpAndDown => 'Up and down';

  @override
  String get trendUpAndDownShort => 'Up and down';

  @override
  String get trendNotEnoughReadings => 'Not enough readings';

  @override
  String trendChangeFromTo(String first, String last, String period) {
    return 'From $first to $last over $period';
  }

  @override
  String trendChangeSameDay(String first, String last) {
    return 'From $first to $last on the same day';
  }

  @override
  String trendOneReading(String value) {
    return 'One reading so far: $value';
  }

  @override
  String trendPeriodDays(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count days',
      one: '1 day',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodWeeks(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count weeks',
      one: '1 week',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodMonths(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count months',
      one: '1 month',
    );
    return '$_temp0';
  }

  @override
  String trendPeriodYears(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count years',
      one: '1 year',
    );
    return '$_temp0';
  }

  @override
  String get trendLegendNoFlag => 'No flag';

  @override
  String get trendSourceReport => 'From a lab report';

  @override
  String get heartScoreHistoryTitle => 'Score over time';

  @override
  String heartScoreContributes(String points) {
    return 'This factor contributes $points out of 100';
  }

  @override
  String heartScoreUnavailableNeed(String what) {
    return 'Unavailable — we need $what to calculate it';
  }

  @override
  String get heartScoreNeedProfile => 'your height and weight in your profile';

  @override
  String get heartScoreNeedLipidsTest => 'a blood lipids test';

  @override
  String get heartScoreNeedGlucoseTest => 'a blood glucose test';

  @override
  String heartScoreFromReport(String date) {
    return 'From a report · $date';
  }

  @override
  String get heartScoreFromReportNoDate => 'From a report';

  @override
  String get heartScoreFromProfile => 'From your profile';

  @override
  String heartScoreAttentionResults(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count results need attention',
      one: '1 result needs attention',
    );
    return '$_temp0';
  }

  @override
  String get heartScoreCantCalculate => 'Your score can\'t be calculated yet';

  @override
  String heartScoreMissing(String missing) {
    return 'Missing: $missing';
  }

  @override
  String get heartScoreListSeparator => ', ';

  @override
  String get heartScoreUploadAction => 'Upload a report';

  @override
  String get heartScoreCompleteProfileAction => 'Complete profile';

  @override
  String alertsUnreadCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count unread alerts',
      one: '1 unread alert',
    );
    return '$_temp0';
  }

  @override
  String get alertsEmptyMessage =>
      'We\'ll let you know when something needs your attention.';

  @override
  String get alertSeverityHigh => 'Important';

  @override
  String get alertSeverityLow => 'Info';

  @override
  String get alertAbnormalTitle => 'Results need your attention';

  @override
  String get alertAbnormalMessage =>
      'Some results in your report are outside the reference range.';

  @override
  String get alertReportFailedTitle => 'Report couldn\'t be processed';

  @override
  String get alertReportFailedMessage =>
      'Try uploading the report again with a clearer file.';

  @override
  String get alertUnsupportedTitle => 'Unsupported report type';

  @override
  String get alertUnsupportedMessage =>
      'We couldn\'t find supported tests in this report.';

  @override
  String get alertProfileTitle => 'Complete your health profile';

  @override
  String get alertProfileMessage =>
      'Some details help us calculate your score accurately.';

  @override
  String get alertBatteryTitle => 'Device battery is low';

  @override
  String get alertBatteryMessage =>
      'Charge your device to keep readings coming.';

  @override
  String get alertNoReadingsTitle => 'No new readings';

  @override
  String get alertNoReadingsMessage => 'Check that your device is connected.';

  @override
  String get alertMealTitle => 'A note about your meal';

  @override
  String get alertMealMessage =>
      'Your meal relates to results in your reports.';

  @override
  String get alertGenericTitle => 'New alert';

  @override
  String get alertActionViewMeal => 'View meal';

  @override
  String get mealFromGallery => 'From gallery';

  @override
  String get mealAnalyzingHint => 'This may take a few seconds.';

  @override
  String get mealUnnamed => 'Meal';

  @override
  String get mealDetailsTitle => 'Meal details';

  @override
  String get mealKcal => 'kcal';

  @override
  String get mealCaloriesUnavailable => 'Couldn\'t estimate calories';

  @override
  String mealFoodCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count foods',
      one: '1 food',
      zero: 'No foods',
    );
    return '$_temp0';
  }

  @override
  String get mealLinkedToReports => 'Linked to your reports';

  @override
  String get mealNotRecognized => 'Not recognized';

  @override
  String get mealLinkedNotesTitle => 'Linked to your report results';

  @override
  String get mealLinkedExplain =>
      'That\'s why this meal is marked “Linked to your reports”.';

  @override
  String mealNoteFallback(String biomarker) {
    return 'This meal relates to your $biomarker result.';
  }

  @override
  String mealNoteSourceLine(String source) {
    return 'Source: $source';
  }

  @override
  String get mealAskAbout => 'Ask about this meal';

  @override
  String get mealAskQuestion => 'What do you think of this meal?';

  @override
  String get mealTryAgain => 'Try again';

  @override
  String get deviceDataStress => 'Stress Estimate';

  @override
  String get bandPhaseDisconnected => 'Disconnected';

  @override
  String get bandPhaseScanning => 'Searching for RepoCare Band…';

  @override
  String get bandPhaseConnecting => 'Connecting…';

  @override
  String get bandPhaseConnected => 'Connected';

  @override
  String bandPhaseReconnecting(int attempt, int total) {
    return 'Reconnecting… ($attempt of $total)';
  }

  @override
  String get bandPhaseSleeping => 'Sleeping';

  @override
  String get bandPhaseWaking => 'Waking…';

  @override
  String get bandPhaseSleepPending => 'Going to sleep…';

  @override
  String get bandPhaseNoData => 'Connected – no data';

  @override
  String get bandActionSleep => 'Sleep Band';

  @override
  String get bandActionWake => 'Wake Band';

  @override
  String get bandActionDisconnect => 'Disconnect';

  @override
  String get bandActionCancel => 'Cancel';

  @override
  String get bandBatteryUnavailable => 'Battery unavailable';

  @override
  String get bandBatteryCharging => 'Charging';

  @override
  String get bandLiveReadings => 'Live readings';

  @override
  String get bandMetricHeartRate => 'Heart Rate';

  @override
  String get bandMetricSpo2 => 'SpO₂ Estimate';

  @override
  String get bandMetricSkinTemp => 'Wrist Skin Temperature';

  @override
  String get bandMetricStress => 'Stress Estimate';

  @override
  String get bandUnitBpm => 'BPM';

  @override
  String get bandConfidenceHigh => 'High confidence';

  @override
  String get bandConfidenceMedium => 'Medium confidence';

  @override
  String get bandConfidenceLow => 'Low confidence';

  @override
  String get bandSpo2Note => 'Uncalibrated prototype estimate';

  @override
  String get bandTempStabilizing => 'Stabilizing';

  @override
  String get bandTempReady => 'Ready';

  @override
  String get bandTempDeviceHeat => 'Device warming';

  @override
  String get bandTempNote =>
      'Skin surface temperature, not core body temperature.';

  @override
  String get bandValueUnavailable => 'Unavailable';

  @override
  String get bandReasonNoContact => 'Rest a fingertip lightly on the sensor';

  @override
  String get bandReasonSettling => 'Settling…';

  @override
  String get bandReasonMeasuring => 'Measuring…';

  @override
  String get bandReasonSensorMissing => 'Pulse sensor not detected';

  @override
  String get bandReasonMotion => 'Keep still';

  @override
  String get bandStressLow => 'Low';

  @override
  String get bandStressModerate => 'Moderate';

  @override
  String get bandStressHigh => 'High';

  @override
  String bandStressScore(int score) {
    return '$score / 100';
  }

  @override
  String get bandStressBaselineNote => 'Compared with your personal baseline';

  @override
  String get bandStressDisclaimer =>
      'Experimental physiological estimate, not a diagnosis.';

  @override
  String bandStressLastResult(String level, String score) {
    return 'Last result: $level ($score)';
  }

  @override
  String get bandStressMsgSensorMissing => 'Pulse sensor not detected';

  @override
  String get bandStressMsgMovement => 'Movement detected – keep still';

  @override
  String get bandStressMsgNotCalibrated =>
      'Not calibrated yet – rest a fingertip on the sensor and sit still for 2 minutes';

  @override
  String get bandStressMsgPlaceFinger =>
      'Rest a fingertip on the sensor and keep still for a 60 s check';

  @override
  String bandStressMsgCalibrating(int seconds) {
    return 'Calibrating – sit still, $seconds s left';
  }

  @override
  String get bandStressMsgWaitingHr =>
      'Calibrating – waiting for valid heart rate';

  @override
  String get bandStressMsgWaitingWindow =>
      'Calibrating – waiting for a clean 2-minute window';

  @override
  String bandStressMsgCalibrationSaved(int seconds) {
    return 'Baseline saved – keep still $seconds s more';
  }

  @override
  String bandStressMsgMeasuring(int seconds) {
    return 'Measuring – keep still, $seconds s left';
  }

  @override
  String get bandStressMsgWaitingBeats => 'Waiting for clean beats';

  @override
  String get bandStressMsgStable => 'Stable result';

  @override
  String get bandStressMsgPreliminary =>
      'Preliminary – keep still for a stable result';

  @override
  String get bandStressMsgSleeping => 'Band is sleeping';

  @override
  String get bandStressMsgDisconnected => 'Band not connected';

  @override
  String get bandSignalGood => 'Good signal';

  @override
  String get bandSignalFair => 'Fair signal';

  @override
  String get bandSignalWeak => 'Weak signal';

  @override
  String get bandSignalNone => 'No signal';

  @override
  String get bandStill => 'Still';

  @override
  String get bandMoving => 'Moving';

  @override
  String get bandUpdatedNow => 'Updated now';

  @override
  String bandUpdatedAgo(int seconds) {
    return 'Updated $seconds s ago';
  }

  @override
  String get bandFingertipHint =>
      'Use light, steady fingertip contact. Do not press the sensor hard.';

  @override
  String get bandSleepingHint =>
      'The band is in standby. Measurements are paused and Bluetooth stays connected.';

  @override
  String get bandWakingHint =>
      'Restarting sensors. Readings settle again before they appear.';

  @override
  String bandSessionProgress(int seconds) {
    return 'Measurement session $seconds s';
  }

  @override
  String bandSavedReadings(int count) {
    return '$count readings saved to RepoCare';
  }

  @override
  String get bandSavingFailed =>
      'Some readings could not be saved. They are not retried.';

  @override
  String get bandRegistering => 'Linking the band to your account…';

  @override
  String get bandRegistrationFailed =>
      'Could not link the band to your account. Readings are not saved yet.';

  @override
  String get bandDemoNotice =>
      'Demo band (emulator). Values are simulated and never saved.';

  @override
  String get bandDemoSimulateLoss => 'Simulate signal loss';

  @override
  String get bandDemoSimulatedTag => 'Simulated';

  @override
  String get bandIssueBluetoothUnsupported =>
      'Bluetooth is not available on this device.';

  @override
  String get bandIssueBluetoothOff =>
      'Bluetooth is off. Turn it on and try again.';

  @override
  String get bandIssuePermissionDenied =>
      'Bluetooth permission was denied. Allow “Nearby devices” for RepoCare in Settings, then try again.';

  @override
  String get bandIssueLocationOff =>
      'Turn on Location services to scan for the band (required on this Android version).';

  @override
  String get bandIssueDeviceNotFound =>
      'RepoCare Band was not found. Make sure it is charged and nearby.';

  @override
  String get bandIssueConnectionFailed =>
      'Could not connect to the band. Try again.';

  @override
  String get bandIssueConnectionLost => 'Connection to the band was lost.';

  @override
  String get bandIssueProtocolUnsupported =>
      'This band sends an unsupported data format. Update the band firmware or the app.';

  @override
  String get bandIssueMissingCharacteristics =>
      'This device does not provide the RepoCare Band service.';

  @override
  String get bandIssueCommandFailed =>
      'The command could not be sent. Try again.';

  @override
  String get bandIssueCommandNotConfirmed =>
      'The band did not confirm the command. Check the connection and try again.';

  @override
  String get bandIssueCommandRejected => 'The band did not accept the command.';

  @override
  String get bandIssueWakeNoData =>
      'The band woke up but has not sent measurements yet.';

  @override
  String get bandTechnicalDetails => 'Technical details';

  @override
  String get bandTechPpgState => 'PPG state';

  @override
  String get bandTechSignalQuality => 'Signal quality';

  @override
  String get bandTechHrConfidence => 'HR confidence';

  @override
  String get bandTechRhythm => 'Rhythm check (autocorrelation)';

  @override
  String get bandTechPrv => 'PRV (RMSSD)';

  @override
  String get bandTechPrvWindow => 'PRV window';

  @override
  String get bandTechCoverage => 'Beat coverage';

  @override
  String get bandTechRejected => 'Rejected beats';

  @override
  String get bandTechSession => 'Session time';

  @override
  String get bandTechSpo2Ratio => 'SpO₂ ratio (R)';

  @override
  String get bandTechPerfusion => 'Perfusion index';

  @override
  String get bandTechMotion => 'Motion RMS';

  @override
  String get bandTechTempState => 'Temperature state';

  @override
  String get bandTechBatteryVoltage => 'Battery voltage';

  @override
  String get bandTechUptime => 'Uptime';

  @override
  String get bandTechBootId => 'Boot ID';

  @override
  String get bandTechSequence => 'Packet sequence';

  @override
  String get bandTechMissed => 'Missed packets';

  @override
  String get bandTechPacketVersion => 'Packet version';

  @override
  String get bandTechBaseline => 'Stress baseline';

  @override
  String get bandTechBaselineNone => 'Not calibrated';

  @override
  String get bandTechBaselineNotSaved =>
      'Kept for this connection only (could not be saved)';

  @override
  String get bandRecalibrate => 'Recalibrate stress baseline';
}
