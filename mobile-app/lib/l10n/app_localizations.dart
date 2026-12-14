import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_ar.dart';
import 'app_localizations_en.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations)!;
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('ar'),
    Locale('en'),
  ];

  /// No description provided for @appTitle.
  ///
  /// In en, this message translates to:
  /// **'RepoCare'**
  String get appTitle;

  /// No description provided for @backTooltip.
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get backTooltip;

  /// No description provided for @repoCareBrand.
  ///
  /// In en, this message translates to:
  /// **'RepoCare'**
  String get repoCareBrand;

  /// No description provided for @smartHealthcare.
  ///
  /// In en, this message translates to:
  /// **'Smart healthcare'**
  String get smartHealthcare;

  /// No description provided for @splashAiHealthBadge.
  ///
  /// In en, this message translates to:
  /// **'AI Health'**
  String get splashAiHealthBadge;

  /// No description provided for @splashTitleYourHealth.
  ///
  /// In en, this message translates to:
  /// **'Your health\n'**
  String get splashTitleYourHealth;

  /// No description provided for @splashTitleIntelligently.
  ///
  /// In en, this message translates to:
  /// **'intelligently\n'**
  String get splashTitleIntelligently;

  /// No description provided for @splashTitleUnderstood.
  ///
  /// In en, this message translates to:
  /// **'understood'**
  String get splashTitleUnderstood;

  /// No description provided for @splashDescription.
  ///
  /// In en, this message translates to:
  /// **'Lab reports, sensor data, and AI insights - all in one secure space.'**
  String get splashDescription;

  /// No description provided for @getStarted.
  ///
  /// In en, this message translates to:
  /// **'Get started'**
  String get getStarted;

  /// No description provided for @alreadyHaveAccount.
  ///
  /// In en, this message translates to:
  /// **'I already have an account'**
  String get alreadyHaveAccount;

  /// No description provided for @splashDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'RepoCare provides educational information, not medical diagnosis. Always consult a clinician.'**
  String get splashDisclaimer;

  /// No description provided for @heartRate.
  ///
  /// In en, this message translates to:
  /// **'Heart rate'**
  String get heartRate;

  /// No description provided for @beatsPerMinute.
  ///
  /// In en, this message translates to:
  /// **'bpm'**
  String get beatsPerMinute;

  /// No description provided for @sensorLive.
  ///
  /// In en, this message translates to:
  /// **'Sensor live'**
  String get sensorLive;

  /// No description provided for @loginWelcomeBack.
  ///
  /// In en, this message translates to:
  /// **'Welcome back'**
  String get loginWelcomeBack;

  /// No description provided for @loginSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Let\'s check in on your health.'**
  String get loginSubtitle;

  /// No description provided for @email.
  ///
  /// In en, this message translates to:
  /// **'Email'**
  String get email;

  /// No description provided for @emailHint.
  ///
  /// In en, this message translates to:
  /// **'ahmed@example.com'**
  String get emailHint;

  /// No description provided for @password.
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get password;

  /// No description provided for @passwordHint.
  ///
  /// In en, this message translates to:
  /// **'Enter your password'**
  String get passwordHint;

  /// No description provided for @forgotPassword.
  ///
  /// In en, this message translates to:
  /// **'Forgot password?'**
  String get forgotPassword;

  /// No description provided for @loginButton.
  ///
  /// In en, this message translates to:
  /// **'Log in'**
  String get loginButton;

  /// No description provided for @newHere.
  ///
  /// In en, this message translates to:
  /// **'New here?'**
  String get newHere;

  /// No description provided for @createAccount.
  ///
  /// In en, this message translates to:
  /// **'Create account'**
  String get createAccount;

  /// No description provided for @continueButton.
  ///
  /// In en, this message translates to:
  /// **'Continue'**
  String get continueButton;

  /// No description provided for @registerStepLabel.
  ///
  /// In en, this message translates to:
  /// **'STEP {currentStep} OF {totalSteps}'**
  String registerStepLabel(int currentStep, int totalSteps);

  /// No description provided for @authStepLabel.
  ///
  /// In en, this message translates to:
  /// **'Step {currentStep} of {totalSteps}'**
  String authStepLabel(int currentStep, int totalSteps);

  /// No description provided for @stepAccount.
  ///
  /// In en, this message translates to:
  /// **'Account'**
  String get stepAccount;

  /// No description provided for @stepProfile.
  ///
  /// In en, this message translates to:
  /// **'Profile'**
  String get stepProfile;

  /// No description provided for @stepHealth.
  ///
  /// In en, this message translates to:
  /// **'Health'**
  String get stepHealth;

  /// No description provided for @registerAccountTitle.
  ///
  /// In en, this message translates to:
  /// **'Account info'**
  String get registerAccountTitle;

  /// No description provided for @registerAccountSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Start with the basics.'**
  String get registerAccountSubtitle;

  /// No description provided for @fullName.
  ///
  /// In en, this message translates to:
  /// **'Full name'**
  String get fullName;

  /// No description provided for @fullNameHint.
  ///
  /// In en, this message translates to:
  /// **'Ahmed'**
  String get fullNameHint;

  /// No description provided for @passwordMinHint.
  ///
  /// In en, this message translates to:
  /// **'At least 8 characters'**
  String get passwordMinHint;

  /// No description provided for @confirmPassword.
  ///
  /// In en, this message translates to:
  /// **'Confirm password'**
  String get confirmPassword;

  /// No description provided for @confirmPasswordHint.
  ///
  /// In en, this message translates to:
  /// **'Re-enter your password'**
  String get confirmPasswordHint;

  /// No description provided for @secureAccountTitle.
  ///
  /// In en, this message translates to:
  /// **'Secure account'**
  String get secureAccountTitle;

  /// No description provided for @secureAccountDescription.
  ///
  /// In en, this message translates to:
  /// **'Encrypted at rest and in transit. You\'re in control.'**
  String get secureAccountDescription;

  /// No description provided for @registerPersonalTitle.
  ///
  /// In en, this message translates to:
  /// **'Personal info'**
  String get registerPersonalTitle;

  /// No description provided for @registerPersonalSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Helps us personalize your insights.'**
  String get registerPersonalSubtitle;

  /// No description provided for @age.
  ///
  /// In en, this message translates to:
  /// **'Age'**
  String get age;

  /// No description provided for @ageHint.
  ///
  /// In en, this message translates to:
  /// **'Enter the age'**
  String get ageHint;

  /// No description provided for @yearsUnit.
  ///
  /// In en, this message translates to:
  /// **'yrs'**
  String get yearsUnit;

  /// No description provided for @height.
  ///
  /// In en, this message translates to:
  /// **'Height'**
  String get height;

  /// No description provided for @heightHint.
  ///
  /// In en, this message translates to:
  /// **'Enter the height'**
  String get heightHint;

  /// No description provided for @centimetersUnit.
  ///
  /// In en, this message translates to:
  /// **'cm'**
  String get centimetersUnit;

  /// No description provided for @weight.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get weight;

  /// No description provided for @weightHint.
  ///
  /// In en, this message translates to:
  /// **'Enter the weight'**
  String get weightHint;

  /// No description provided for @kilogramsUnit.
  ///
  /// In en, this message translates to:
  /// **'kg'**
  String get kilogramsUnit;

  /// No description provided for @gender.
  ///
  /// In en, this message translates to:
  /// **'Gender'**
  String get gender;

  /// No description provided for @female.
  ///
  /// In en, this message translates to:
  /// **'Female'**
  String get female;

  /// No description provided for @male.
  ///
  /// In en, this message translates to:
  /// **'Male'**
  String get male;

  /// No description provided for @healthProfileTitle.
  ///
  /// In en, this message translates to:
  /// **'Your health profile'**
  String get healthProfileTitle;

  /// No description provided for @healthProfileDescription.
  ///
  /// In en, this message translates to:
  /// **'We\'ll calibrate ranges and insights to your body.'**
  String get healthProfileDescription;

  /// No description provided for @registerHealthTitle.
  ///
  /// In en, this message translates to:
  /// **'Health info'**
  String get registerHealthTitle;

  /// No description provided for @registerHealthSubtitle.
  ///
  /// In en, this message translates to:
  /// **'You can change these later.'**
  String get registerHealthSubtitle;

  /// No description provided for @chronicConditions.
  ///
  /// In en, this message translates to:
  /// **'Chronic conditions'**
  String get chronicConditions;

  /// No description provided for @selectAnyThatApply.
  ///
  /// In en, this message translates to:
  /// **'Select any that apply'**
  String get selectAnyThatApply;

  /// No description provided for @conditionDiabetes.
  ///
  /// In en, this message translates to:
  /// **'Diabetes'**
  String get conditionDiabetes;

  /// No description provided for @conditionHypertension.
  ///
  /// In en, this message translates to:
  /// **'Hypertension'**
  String get conditionHypertension;

  /// No description provided for @conditionHeartDisease.
  ///
  /// In en, this message translates to:
  /// **'Heart Disease'**
  String get conditionHeartDisease;

  /// No description provided for @conditionKidneyDisease.
  ///
  /// In en, this message translates to:
  /// **'Kidney Disease'**
  String get conditionKidneyDisease;

  /// No description provided for @conditionThyroidDisorder.
  ///
  /// In en, this message translates to:
  /// **'Thyroid Disorder'**
  String get conditionThyroidDisorder;

  /// No description provided for @conditionOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get conditionOther;

  /// No description provided for @healthGoals.
  ///
  /// In en, this message translates to:
  /// **'Health goals'**
  String get healthGoals;

  /// No description provided for @healthGoalsSubtitle.
  ///
  /// In en, this message translates to:
  /// **'What do you want to focus on?'**
  String get healthGoalsSubtitle;

  /// No description provided for @goalControlBloodSugar.
  ///
  /// In en, this message translates to:
  /// **'Control Blood Sugar'**
  String get goalControlBloodSugar;

  /// No description provided for @goalImproveHeartHealth.
  ///
  /// In en, this message translates to:
  /// **'Improve Heart Health'**
  String get goalImproveHeartHealth;

  /// No description provided for @goalMonitorVitalSigns.
  ///
  /// In en, this message translates to:
  /// **'Monitor Vital Signs'**
  String get goalMonitorVitalSigns;

  /// No description provided for @goalUnderstandMedicalReports.
  ///
  /// In en, this message translates to:
  /// **'Understand Medical Reports'**
  String get goalUnderstandMedicalReports;

  /// No description provided for @addConditionHint.
  ///
  /// In en, this message translates to:
  /// **'Add your condition'**
  String get addConditionHint;

  /// No description provided for @addConditionTooltip.
  ///
  /// In en, this message translates to:
  /// **'Add condition'**
  String get addConditionTooltip;

  /// No description provided for @addGoalHint.
  ///
  /// In en, this message translates to:
  /// **'Add your health goal'**
  String get addGoalHint;

  /// No description provided for @addGoalTooltip.
  ///
  /// In en, this message translates to:
  /// **'Add goal'**
  String get addGoalTooltip;

  /// No description provided for @insightsCardTitle.
  ///
  /// In en, this message translates to:
  /// **'Personalize your insights'**
  String get insightsCardTitle;

  /// No description provided for @insightsCardDescription.
  ///
  /// In en, this message translates to:
  /// **'We tune AI explanations and alerts to what matters to you.'**
  String get insightsCardDescription;

  /// No description provided for @consentTitle.
  ///
  /// In en, this message translates to:
  /// **'Your data, your control'**
  String get consentTitle;

  /// No description provided for @consentDescription.
  ///
  /// In en, this message translates to:
  /// **'RepoCare securely processes your reports, sensor readings, and AI conversations. Your control and privacy come first.'**
  String get consentDescription;

  /// No description provided for @processHealthData.
  ///
  /// In en, this message translates to:
  /// **'Process health data'**
  String get processHealthData;

  /// No description provided for @requiredLabel.
  ///
  /// In en, this message translates to:
  /// **'Required'**
  String get requiredLabel;

  /// No description provided for @processHealthDataDescription.
  ///
  /// In en, this message translates to:
  /// **'Required to analyze reports, summarize readings, and generate insights.'**
  String get processHealthDataDescription;

  /// No description provided for @processHealthDataError.
  ///
  /// In en, this message translates to:
  /// **'Please enable Process health data to continue.'**
  String get processHealthDataError;

  /// No description provided for @shareWithCareTeam.
  ///
  /// In en, this message translates to:
  /// **'Share with care team'**
  String get shareWithCareTeam;

  /// No description provided for @optionalLabel.
  ///
  /// In en, this message translates to:
  /// **'Optional'**
  String get optionalLabel;

  /// No description provided for @shareWithCareTeamDescription.
  ///
  /// In en, this message translates to:
  /// **'Allow future sharing with care providers you choose.'**
  String get shareWithCareTeamDescription;

  /// No description provided for @readPrivacyPolicy.
  ///
  /// In en, this message translates to:
  /// **'Read full Privacy Policy'**
  String get readPrivacyPolicy;

  /// No description provided for @agreeContinue.
  ///
  /// In en, this message translates to:
  /// **'I agree, continue'**
  String get agreeContinue;

  /// No description provided for @validationEmailRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your email.'**
  String get validationEmailRequired;

  /// No description provided for @validationPasswordRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your password.'**
  String get validationPasswordRequired;

  /// No description provided for @validationFullNameRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your full name.'**
  String get validationFullNameRequired;

  /// No description provided for @validationConfirmPasswordRequired.
  ///
  /// In en, this message translates to:
  /// **'Please confirm your password.'**
  String get validationConfirmPasswordRequired;

  /// No description provided for @validationInvalidEmail.
  ///
  /// In en, this message translates to:
  /// **'Please enter a valid email address.'**
  String get validationInvalidEmail;

  /// No description provided for @validationPasswordsDoNotMatch.
  ///
  /// In en, this message translates to:
  /// **'Passwords do not match.'**
  String get validationPasswordsDoNotMatch;

  /// No description provided for @authErrorInvalidEmail.
  ///
  /// In en, this message translates to:
  /// **'The email address is not valid.'**
  String get authErrorInvalidEmail;

  /// No description provided for @authErrorUserNotFound.
  ///
  /// In en, this message translates to:
  /// **'No account was found for this email.'**
  String get authErrorUserNotFound;

  /// No description provided for @authErrorWrongPassword.
  ///
  /// In en, this message translates to:
  /// **'The password is incorrect.'**
  String get authErrorWrongPassword;

  /// No description provided for @authErrorInvalidCredentials.
  ///
  /// In en, this message translates to:
  /// **'The email or password is incorrect.'**
  String get authErrorInvalidCredentials;

  /// No description provided for @authErrorEmailAlreadyInUse.
  ///
  /// In en, this message translates to:
  /// **'This email is already in use.'**
  String get authErrorEmailAlreadyInUse;

  /// No description provided for @authErrorWeakPassword.
  ///
  /// In en, this message translates to:
  /// **'The password is too weak. Use at least 8 characters.'**
  String get authErrorWeakPassword;

  /// No description provided for @authErrorNetworkRequestFailed.
  ///
  /// In en, this message translates to:
  /// **'Unable to connect. Check your internet and try again.'**
  String get authErrorNetworkRequestFailed;

  /// No description provided for @authErrorTooManyRequests.
  ///
  /// In en, this message translates to:
  /// **'Too many attempts. Please try again later.'**
  String get authErrorTooManyRequests;

  /// No description provided for @authErrorDefault.
  ///
  /// In en, this message translates to:
  /// **'Something went wrong. Please try again.'**
  String get authErrorDefault;

  /// No description provided for @forgotPasswordTitle.
  ///
  /// In en, this message translates to:
  /// **'Reset your password'**
  String get forgotPasswordTitle;

  /// No description provided for @forgotPasswordSubtitle.
  ///
  /// In en, this message translates to:
  /// **'We\'ll email you a reset link.'**
  String get forgotPasswordSubtitle;

  /// No description provided for @forgotPasswordSend.
  ///
  /// In en, this message translates to:
  /// **'Send link'**
  String get forgotPasswordSend;

  /// No description provided for @forgotPasswordSuccessTitle.
  ///
  /// In en, this message translates to:
  /// **'Check your email'**
  String get forgotPasswordSuccessTitle;

  /// No description provided for @forgotPasswordSuccessBody.
  ///
  /// In en, this message translates to:
  /// **'We sent a reset link to {email}'**
  String forgotPasswordSuccessBody(String email);

  /// No description provided for @done.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get done;

  /// No description provided for @privacyPolicy.
  ///
  /// In en, this message translates to:
  /// **'Privacy policy'**
  String get privacyPolicy;

  /// No description provided for @privacyPolicyUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Unable to open the privacy policy'**
  String get privacyPolicyUnavailable;

  /// No description provided for @emailAddressCopied.
  ///
  /// In en, this message translates to:
  /// **'Email address copied'**
  String get emailAddressCopied;

  /// No description provided for @showPasswordTooltip.
  ///
  /// In en, this message translates to:
  /// **'Show password'**
  String get showPasswordTooltip;

  /// No description provided for @hidePasswordTooltip.
  ///
  /// In en, this message translates to:
  /// **'Hide password'**
  String get hidePasswordTooltip;

  /// No description provided for @validationAgeRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your age.'**
  String get validationAgeRequired;

  /// No description provided for @validationAgeInvalid.
  ///
  /// In en, this message translates to:
  /// **'Please enter a valid age.'**
  String get validationAgeInvalid;

  /// No description provided for @validationHeightRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your height.'**
  String get validationHeightRequired;

  /// No description provided for @validationHeightInvalid.
  ///
  /// In en, this message translates to:
  /// **'Please enter a valid height.'**
  String get validationHeightInvalid;

  /// No description provided for @validationWeightRequired.
  ///
  /// In en, this message translates to:
  /// **'Please enter your weight.'**
  String get validationWeightRequired;

  /// No description provided for @validationWeightInvalid.
  ///
  /// In en, this message translates to:
  /// **'Please enter a valid weight.'**
  String get validationWeightInvalid;

  /// No description provided for @registrationDraftIncomplete.
  ///
  /// In en, this message translates to:
  /// **'Some registration details are missing. Please review the previous steps.'**
  String get registrationDraftIncomplete;

  /// No description provided for @registrationNotCompleted.
  ///
  /// In en, this message translates to:
  /// **'Registration could not be completed. Please try again.'**
  String get registrationNotCompleted;

  /// No description provided for @completeRegistrationFailed.
  ///
  /// In en, this message translates to:
  /// **'Unable to finish registration. Please try again.'**
  String get completeRegistrationFailed;

  /// No description provided for @checkingAccountStatus.
  ///
  /// In en, this message translates to:
  /// **'Checking your account...'**
  String get checkingAccountStatus;

  /// No description provided for @authStartupFailed.
  ///
  /// In en, this message translates to:
  /// **'We are preparing your account. Please try again.'**
  String get authStartupFailed;

  /// No description provided for @retryButton.
  ///
  /// In en, this message translates to:
  /// **'Retry'**
  String get retryButton;

  /// No description provided for @aiShortLabel.
  ///
  /// In en, this message translates to:
  /// **'AI'**
  String get aiShortLabel;

  /// No description provided for @home.
  ///
  /// In en, this message translates to:
  /// **'Home'**
  String get home;

  /// No description provided for @reports.
  ///
  /// In en, this message translates to:
  /// **'Reports'**
  String get reports;

  /// No description provided for @ask.
  ///
  /// In en, this message translates to:
  /// **'Ask'**
  String get ask;

  /// No description provided for @devices.
  ///
  /// In en, this message translates to:
  /// **'Devices'**
  String get devices;

  /// No description provided for @profile.
  ///
  /// In en, this message translates to:
  /// **'Profile'**
  String get profile;

  /// No description provided for @editProfile.
  ///
  /// In en, this message translates to:
  /// **'Edit profile'**
  String get editProfile;

  /// No description provided for @saveChanges.
  ///
  /// In en, this message translates to:
  /// **'Save changes'**
  String get saveChanges;

  /// No description provided for @cancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get cancel;

  /// No description provided for @basicInformation.
  ///
  /// In en, this message translates to:
  /// **'Basic information'**
  String get basicInformation;

  /// No description provided for @personalDetails.
  ///
  /// In en, this message translates to:
  /// **'Personal details'**
  String get personalDetails;

  /// No description provided for @bodyMetrics.
  ///
  /// In en, this message translates to:
  /// **'Body metrics'**
  String get bodyMetrics;

  /// No description provided for @healthDetails.
  ///
  /// In en, this message translates to:
  /// **'Health details'**
  String get healthDetails;

  /// No description provided for @allergiesAndMedications.
  ///
  /// In en, this message translates to:
  /// **'Allergies & medications'**
  String get allergiesAndMedications;

  /// No description provided for @profileHealthProfile.
  ///
  /// In en, this message translates to:
  /// **'Health profile'**
  String get profileHealthProfile;

  /// No description provided for @conditionsAndGoals.
  ///
  /// In en, this message translates to:
  /// **'Conditions & goals'**
  String get conditionsAndGoals;

  /// No description provided for @allergies.
  ///
  /// In en, this message translates to:
  /// **'Allergies'**
  String get allergies;

  /// No description provided for @medications.
  ///
  /// In en, this message translates to:
  /// **'Medications'**
  String get medications;

  /// No description provided for @add.
  ///
  /// In en, this message translates to:
  /// **'Add'**
  String get add;

  /// No description provided for @remove.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get remove;

  /// No description provided for @enterValue.
  ///
  /// In en, this message translates to:
  /// **'Enter value'**
  String get enterValue;

  /// No description provided for @profileUpdatedSuccessfully.
  ///
  /// In en, this message translates to:
  /// **'Profile updated successfully'**
  String get profileUpdatedSuccessfully;

  /// No description provided for @unableToUpdateProfile.
  ///
  /// In en, this message translates to:
  /// **'Unable to update profile'**
  String get unableToUpdateProfile;

  /// No description provided for @fullNameRequired.
  ///
  /// In en, this message translates to:
  /// **'Full name is required'**
  String get fullNameRequired;

  /// No description provided for @enterValidAge.
  ///
  /// In en, this message translates to:
  /// **'Enter a valid age'**
  String get enterValidAge;

  /// No description provided for @selectGender.
  ///
  /// In en, this message translates to:
  /// **'Select a gender'**
  String get selectGender;

  /// No description provided for @enterValidHeight.
  ///
  /// In en, this message translates to:
  /// **'Enter a valid height'**
  String get enterValidHeight;

  /// No description provided for @enterValidWeight.
  ///
  /// In en, this message translates to:
  /// **'Enter a valid weight'**
  String get enterValidWeight;

  /// No description provided for @discardChanges.
  ///
  /// In en, this message translates to:
  /// **'Discard changes?'**
  String get discardChanges;

  /// No description provided for @youHaveUnsavedChanges.
  ///
  /// In en, this message translates to:
  /// **'You have unsaved changes'**
  String get youHaveUnsavedChanges;

  /// No description provided for @stay.
  ///
  /// In en, this message translates to:
  /// **'Stay'**
  String get stay;

  /// No description provided for @discard.
  ///
  /// In en, this message translates to:
  /// **'Discard'**
  String get discard;

  /// No description provided for @editProfileInfoNote.
  ///
  /// In en, this message translates to:
  /// **'This information helps RepoCare read your reports in context. It is stored on your account only.'**
  String get editProfileInfoNote;

  /// No description provided for @noChronicConditionsAdded.
  ///
  /// In en, this message translates to:
  /// **'No chronic conditions added'**
  String get noChronicConditionsAdded;

  /// No description provided for @noHealthGoalsAdded.
  ///
  /// In en, this message translates to:
  /// **'No health goals added'**
  String get noHealthGoalsAdded;

  /// No description provided for @noAllergiesAdded.
  ///
  /// In en, this message translates to:
  /// **'No allergies added'**
  String get noAllergiesAdded;

  /// No description provided for @noMedicationsAdded.
  ///
  /// In en, this message translates to:
  /// **'No medications added'**
  String get noMedicationsAdded;

  /// No description provided for @completeYourHealthProfile.
  ///
  /// In en, this message translates to:
  /// **'Complete your health profile'**
  String get completeYourHealthProfile;

  /// No description provided for @addAllergiesAndMedicationsWhenAvailable.
  ///
  /// In en, this message translates to:
  /// **'Add allergies and medications when available.'**
  String get addAllergiesAndMedicationsWhenAvailable;

  /// No description provided for @settings.
  ///
  /// In en, this message translates to:
  /// **'Settings'**
  String get settings;

  /// No description provided for @privacyAndConsent.
  ///
  /// In en, this message translates to:
  /// **'Privacy & consent'**
  String get privacyAndConsent;

  /// No description provided for @notificationsAndAlerts.
  ///
  /// In en, this message translates to:
  /// **'Notifications & alerts'**
  String get notificationsAndAlerts;

  /// No description provided for @language.
  ///
  /// In en, this message translates to:
  /// **'Language'**
  String get language;

  /// No description provided for @languageEnglish.
  ///
  /// In en, this message translates to:
  /// **'English'**
  String get languageEnglish;

  /// No description provided for @languageArabic.
  ///
  /// In en, this message translates to:
  /// **'العربية'**
  String get languageArabic;

  /// No description provided for @languageSystem.
  ///
  /// In en, this message translates to:
  /// **'Auto'**
  String get languageSystem;

  /// No description provided for @languageSystemHint.
  ///
  /// In en, this message translates to:
  /// **'Follows your device'**
  String get languageSystemHint;

  /// No description provided for @signOut.
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get signOut;

  /// No description provided for @unableToLoadProfile.
  ///
  /// In en, this message translates to:
  /// **'Unable to load profile'**
  String get unableToLoadProfile;

  /// No description provided for @notProvided.
  ///
  /// In en, this message translates to:
  /// **'Not provided'**
  String get notProvided;

  /// No description provided for @yearsOld.
  ///
  /// In en, this message translates to:
  /// **'{age} years old'**
  String yearsOld(int age);

  /// No description provided for @profileNone.
  ///
  /// In en, this message translates to:
  /// **'None'**
  String get profileNone;

  /// No description provided for @profileLanguageHint.
  ///
  /// In en, this message translates to:
  /// **'Changes the whole app language'**
  String get profileLanguageHint;

  /// No description provided for @editProfileEmailLocked.
  ///
  /// In en, this message translates to:
  /// **'Your email can\'t be changed here'**
  String get editProfileEmailLocked;

  /// No description provided for @goodMorning.
  ///
  /// In en, this message translates to:
  /// **'Good morning'**
  String get goodMorning;

  /// No description provided for @goodAfternoon.
  ///
  /// In en, this message translates to:
  /// **'Good afternoon'**
  String get goodAfternoon;

  /// No description provided for @goodEvening.
  ///
  /// In en, this message translates to:
  /// **'Good evening'**
  String get goodEvening;

  /// No description provided for @healthScore.
  ///
  /// In en, this message translates to:
  /// **'Health score'**
  String get healthScore;

  /// No description provided for @notEnoughDataYet.
  ///
  /// In en, this message translates to:
  /// **'Not enough data yet'**
  String get notEnoughDataYet;

  /// No description provided for @uploadReportOrConnectDevice.
  ///
  /// In en, this message translates to:
  /// **'Upload a report or connect a device to build your health summary.'**
  String get uploadReportOrConnectDevice;

  /// No description provided for @latestReadings.
  ///
  /// In en, this message translates to:
  /// **'Latest readings'**
  String get latestReadings;

  /// No description provided for @noConnectedReadingsYet.
  ///
  /// In en, this message translates to:
  /// **'No connected readings yet'**
  String get noConnectedReadingsYet;

  /// No description provided for @connectDeviceToSeeLatestVitals.
  ///
  /// In en, this message translates to:
  /// **'Connect a device to see your latest vitals here.'**
  String get connectDeviceToSeeLatestVitals;

  /// No description provided for @connectMoreDevices.
  ///
  /// In en, this message translates to:
  /// **'Connect more devices'**
  String get connectMoreDevices;

  /// No description provided for @connectDevice.
  ///
  /// In en, this message translates to:
  /// **'Connect device'**
  String get connectDevice;

  /// No description provided for @quickActions.
  ///
  /// In en, this message translates to:
  /// **'Quick actions'**
  String get quickActions;

  /// No description provided for @uploadReport.
  ///
  /// In en, this message translates to:
  /// **'Upload report'**
  String get uploadReport;

  /// No description provided for @uploadReportButton.
  ///
  /// In en, this message translates to:
  /// **'Upload report'**
  String get uploadReportButton;

  /// No description provided for @choosePdfOrImage.
  ///
  /// In en, this message translates to:
  /// **'Choose PDF or image'**
  String get choosePdfOrImage;

  /// No description provided for @supportedReportFileTypes.
  ///
  /// In en, this message translates to:
  /// **'PDF · JPG · JPEG · PNG'**
  String get supportedReportFileTypes;

  /// No description provided for @pdf.
  ///
  /// In en, this message translates to:
  /// **'PDF'**
  String get pdf;

  /// No description provided for @image.
  ///
  /// In en, this message translates to:
  /// **'Image'**
  String get image;

  /// No description provided for @uploadMedicalReportToSeeHere.
  ///
  /// In en, this message translates to:
  /// **'Upload a medical report to see it here.'**
  String get uploadMedicalReportToSeeHere;

  /// No description provided for @askRepoCare.
  ///
  /// In en, this message translates to:
  /// **'Ask RepoCare'**
  String get askRepoCare;

  /// No description provided for @mealAnalysis.
  ///
  /// In en, this message translates to:
  /// **'Meal analysis'**
  String get mealAnalysis;

  /// No description provided for @topInsights.
  ///
  /// In en, this message translates to:
  /// **'Top insights'**
  String get topInsights;

  /// No description provided for @viewAll.
  ///
  /// In en, this message translates to:
  /// **'View all'**
  String get viewAll;

  /// No description provided for @latestReport.
  ///
  /// In en, this message translates to:
  /// **'Latest report'**
  String get latestReport;

  /// No description provided for @allReports.
  ///
  /// In en, this message translates to:
  /// **'All reports'**
  String get allReports;

  /// No description provided for @noReportsYet.
  ///
  /// In en, this message translates to:
  /// **'No reports yet'**
  String get noReportsYet;

  /// No description provided for @uploadMedicalReportToSeeInsights.
  ///
  /// In en, this message translates to:
  /// **'Upload a medical report to see insights here.'**
  String get uploadMedicalReportToSeeInsights;

  /// No description provided for @comingSoon.
  ///
  /// In en, this message translates to:
  /// **'Coming soon'**
  String get comingSoon;

  /// No description provided for @retry.
  ///
  /// In en, this message translates to:
  /// **'Retry'**
  String get retry;

  /// No description provided for @completed.
  ///
  /// In en, this message translates to:
  /// **'Completed'**
  String get completed;

  /// No description provided for @processing.
  ///
  /// In en, this message translates to:
  /// **'Processing'**
  String get processing;

  /// No description provided for @failed.
  ///
  /// In en, this message translates to:
  /// **'Failed'**
  String get failed;

  /// No description provided for @unsupported.
  ///
  /// In en, this message translates to:
  /// **'Unsupported'**
  String get unsupported;

  /// No description provided for @completeBloodCount.
  ///
  /// In en, this message translates to:
  /// **'Complete Blood Count'**
  String get completeBloodCount;

  /// No description provided for @liverFunction.
  ///
  /// In en, this message translates to:
  /// **'Liver Function'**
  String get liverFunction;

  /// No description provided for @kidneyFunction.
  ///
  /// In en, this message translates to:
  /// **'Kidney Function'**
  String get kidneyFunction;

  /// No description provided for @lipidProfile.
  ///
  /// In en, this message translates to:
  /// **'Lipid Profile'**
  String get lipidProfile;

  /// No description provided for @bloodGlucose.
  ///
  /// In en, this message translates to:
  /// **'Blood Glucose'**
  String get bloodGlucose;

  /// No description provided for @mixedReport.
  ///
  /// In en, this message translates to:
  /// **'Mixed Report'**
  String get mixedReport;

  /// No description provided for @mixedMultipleTests.
  ///
  /// In en, this message translates to:
  /// **'Mixed / Multiple Tests'**
  String get mixedMultipleTests;

  /// No description provided for @reportType.
  ///
  /// In en, this message translates to:
  /// **'Report type'**
  String get reportType;

  /// No description provided for @chooseClosestReportType.
  ///
  /// In en, this message translates to:
  /// **'Choose the closest type. RepoCare will detect the actual report contents during processing.'**
  String get chooseClosestReportType;

  /// No description provided for @reportDate.
  ///
  /// In en, this message translates to:
  /// **'Report date'**
  String get reportDate;

  /// No description provided for @reportDateHelper.
  ///
  /// In en, this message translates to:
  /// **'The date the test was performed or issued.'**
  String get reportDateHelper;

  /// No description provided for @selectDate.
  ///
  /// In en, this message translates to:
  /// **'Select date'**
  String get selectDate;

  /// No description provided for @reportName.
  ///
  /// In en, this message translates to:
  /// **'Report name'**
  String get reportName;

  /// No description provided for @reportNameHint.
  ///
  /// In en, this message translates to:
  /// **'e.g. Annual Lab Report'**
  String get reportNameHint;

  /// No description provided for @chooseFile.
  ///
  /// In en, this message translates to:
  /// **'Choose a file'**
  String get chooseFile;

  /// No description provided for @changeFile.
  ///
  /// In en, this message translates to:
  /// **'Change file'**
  String get changeFile;

  /// No description provided for @removeFile.
  ///
  /// In en, this message translates to:
  /// **'Remove file'**
  String get removeFile;

  /// No description provided for @reportUploadPrivacyNote.
  ///
  /// In en, this message translates to:
  /// **'Your report is securely processed to extract supported health information.'**
  String get reportUploadPrivacyNote;

  /// No description provided for @reportUploadedSuccessfully.
  ///
  /// In en, this message translates to:
  /// **'Report uploaded successfully.'**
  String get reportUploadedSuccessfully;

  /// No description provided for @processingHasStarted.
  ///
  /// In en, this message translates to:
  /// **'Processing has started.'**
  String get processingHasStarted;

  /// No description provided for @reportUploadedSuccessfullyProcessingStarted.
  ///
  /// In en, this message translates to:
  /// **'Report uploaded successfully. Processing has started.'**
  String get reportUploadedSuccessfullyProcessingStarted;

  /// No description provided for @unableToUploadReport.
  ///
  /// In en, this message translates to:
  /// **'Unable to upload report.'**
  String get unableToUploadReport;

  /// No description provided for @unableToUploadReportTryAgain.
  ///
  /// In en, this message translates to:
  /// **'Unable to upload report. Try again.'**
  String get unableToUploadReportTryAgain;

  /// No description provided for @pleaseSelectSupportedFile.
  ///
  /// In en, this message translates to:
  /// **'Please select a supported file.'**
  String get pleaseSelectSupportedFile;

  /// No description provided for @pleaseSelectPdfJpgJpegPngFile.
  ///
  /// In en, this message translates to:
  /// **'Please select a PDF, JPG, JPEG, or PNG file.'**
  String get pleaseSelectPdfJpgJpegPngFile;

  /// No description provided for @pleaseSelectReportType.
  ///
  /// In en, this message translates to:
  /// **'Please select a report type.'**
  String get pleaseSelectReportType;

  /// No description provided for @pleaseSelectReportDate.
  ///
  /// In en, this message translates to:
  /// **'Please select a report date.'**
  String get pleaseSelectReportDate;

  /// No description provided for @futureDatesNotAllowed.
  ///
  /// In en, this message translates to:
  /// **'Future dates are not allowed.'**
  String get futureDatesNotAllowed;

  /// No description provided for @fileTooLarge.
  ///
  /// In en, this message translates to:
  /// **'The selected file is too large.'**
  String get fileTooLarge;

  /// No description provided for @unableToLoadReports.
  ///
  /// In en, this message translates to:
  /// **'Unable to load reports.'**
  String get unableToLoadReports;

  /// No description provided for @reportResults.
  ///
  /// In en, this message translates to:
  /// **'Report results'**
  String get reportResults;

  /// No description provided for @reportDetails.
  ///
  /// In en, this message translates to:
  /// **'Report details'**
  String get reportDetails;

  /// No description provided for @detectedPanels.
  ///
  /// In en, this message translates to:
  /// **'Detected panels'**
  String get detectedPanels;

  /// No description provided for @biomarkerResults.
  ///
  /// In en, this message translates to:
  /// **'Biomarker results'**
  String get biomarkerResults;

  /// No description provided for @value.
  ///
  /// In en, this message translates to:
  /// **'Value'**
  String get value;

  /// No description provided for @referenceRange.
  ///
  /// In en, this message translates to:
  /// **'Reference range'**
  String get referenceRange;

  /// No description provided for @normal.
  ///
  /// In en, this message translates to:
  /// **'Normal'**
  String get normal;

  /// No description provided for @high.
  ///
  /// In en, this message translates to:
  /// **'High'**
  String get high;

  /// No description provided for @low.
  ///
  /// In en, this message translates to:
  /// **'Low'**
  String get low;

  /// No description provided for @notAvailable.
  ///
  /// In en, this message translates to:
  /// **'Not available'**
  String get notAvailable;

  /// No description provided for @referenceNotAvailable.
  ///
  /// In en, this message translates to:
  /// **'Reference not available'**
  String get referenceNotAvailable;

  /// No description provided for @processingYourReport.
  ///
  /// In en, this message translates to:
  /// **'Processing your report'**
  String get processingYourReport;

  /// No description provided for @yourReportIsStillBeingProcessed.
  ///
  /// In en, this message translates to:
  /// **'Your report is still being processed.'**
  String get yourReportIsStillBeingProcessed;

  /// No description provided for @unableToLoadReport.
  ///
  /// In en, this message translates to:
  /// **'Unable to load report'**
  String get unableToLoadReport;

  /// No description provided for @insights.
  ///
  /// In en, this message translates to:
  /// **'Insights'**
  String get insights;

  /// No description provided for @insightsUnavailableYet.
  ///
  /// In en, this message translates to:
  /// **'Insights are not available yet.'**
  String get insightsUnavailableYet;

  /// No description provided for @recommendedFollowUp.
  ///
  /// In en, this message translates to:
  /// **'Recommended follow-up'**
  String get recommendedFollowUp;

  /// No description provided for @askRepoCareAi.
  ///
  /// In en, this message translates to:
  /// **'Ask RepoCare AI'**
  String get askRepoCareAi;

  /// No description provided for @biomarkerDetails.
  ///
  /// In en, this message translates to:
  /// **'Biomarker details'**
  String get biomarkerDetails;

  /// No description provided for @biomarkerNotFound.
  ///
  /// In en, this message translates to:
  /// **'Biomarker not found'**
  String get biomarkerNotFound;

  /// No description provided for @reference.
  ///
  /// In en, this message translates to:
  /// **'Reference'**
  String get reference;

  /// No description provided for @lastTest.
  ///
  /// In en, this message translates to:
  /// **'Last test'**
  String get lastTest;

  /// No description provided for @whyThisMatters.
  ///
  /// In en, this message translates to:
  /// **'Why this matters'**
  String get whyThisMatters;

  /// No description provided for @askAboutThis.
  ///
  /// In en, this message translates to:
  /// **'Ask about this'**
  String get askAboutThis;

  /// No description provided for @noAdditionalBiomarkerInfo.
  ///
  /// In en, this message translates to:
  /// **'No additional information is available for this biomarker right now.'**
  String get noAdditionalBiomarkerInfo;

  /// No description provided for @unsupportedReportDescription.
  ///
  /// In en, this message translates to:
  /// **'This report does not contain a currently supported laboratory panel.'**
  String get unsupportedReportDescription;

  /// No description provided for @reportProcessingFailed.
  ///
  /// In en, this message translates to:
  /// **'Report processing failed'**
  String get reportProcessingFailed;

  /// No description provided for @retryProcessing.
  ///
  /// In en, this message translates to:
  /// **'Retry processing'**
  String get retryProcessing;

  /// No description provided for @retrying.
  ///
  /// In en, this message translates to:
  /// **'Retrying'**
  String get retrying;

  /// No description provided for @unableToRetryReport.
  ///
  /// In en, this message translates to:
  /// **'Unable to retry report'**
  String get unableToRetryReport;

  /// No description provided for @deleteReport.
  ///
  /// In en, this message translates to:
  /// **'Delete report'**
  String get deleteReport;

  /// No description provided for @deleteReportQuestion.
  ///
  /// In en, this message translates to:
  /// **'Delete report?'**
  String get deleteReportQuestion;

  /// No description provided for @deleteReportConfirmation.
  ///
  /// In en, this message translates to:
  /// **'This report and its related data will be permanently deleted. This action cannot be undone.'**
  String get deleteReportConfirmation;

  /// No description provided for @delete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get delete;

  /// No description provided for @deleting.
  ///
  /// In en, this message translates to:
  /// **'Deleting'**
  String get deleting;

  /// No description provided for @reportDeletedSuccessfully.
  ///
  /// In en, this message translates to:
  /// **'Report deleted successfully.'**
  String get reportDeletedSuccessfully;

  /// No description provided for @unableToDeleteReport.
  ///
  /// In en, this message translates to:
  /// **'Unable to delete report'**
  String get unableToDeleteReport;

  /// No description provided for @viewOriginalReport.
  ///
  /// In en, this message translates to:
  /// **'View original report'**
  String get viewOriginalReport;

  /// No description provided for @originalReport.
  ///
  /// In en, this message translates to:
  /// **'Original report'**
  String get originalReport;

  /// No description provided for @unableToLoadOriginalReport.
  ///
  /// In en, this message translates to:
  /// **'Unable to load original report'**
  String get unableToLoadOriginalReport;

  /// No description provided for @unsupportedFileType.
  ///
  /// In en, this message translates to:
  /// **'Unsupported file type'**
  String get unsupportedFileType;

  /// No description provided for @fileNotFound.
  ///
  /// In en, this message translates to:
  /// **'File not found'**
  String get fileNotFound;

  /// No description provided for @tryAgain.
  ///
  /// In en, this message translates to:
  /// **'Try again.'**
  String get tryAgain;

  /// No description provided for @unableToLoadDashboard.
  ///
  /// In en, this message translates to:
  /// **'Unable to load dashboard'**
  String get unableToLoadDashboard;

  /// No description provided for @unableToLoadLatestReadings.
  ///
  /// In en, this message translates to:
  /// **'Unable to load latest readings'**
  String get unableToLoadLatestReadings;

  /// No description provided for @glucose.
  ///
  /// In en, this message translates to:
  /// **'Glucose'**
  String get glucose;

  /// No description provided for @spo2.
  ///
  /// In en, this message translates to:
  /// **'SpO₂'**
  String get spo2;

  /// No description provided for @stressLevel.
  ///
  /// In en, this message translates to:
  /// **'Stress'**
  String get stressLevel;

  /// No description provided for @heartRateDashboard.
  ///
  /// In en, this message translates to:
  /// **'Heart Rate'**
  String get heartRateDashboard;

  /// No description provided for @latestSummary.
  ///
  /// In en, this message translates to:
  /// **'Latest summary'**
  String get latestSummary;

  /// No description provided for @noInsightsYet.
  ///
  /// In en, this message translates to:
  /// **'No insights yet'**
  String get noInsightsYet;

  /// No description provided for @dashboardFallbackName.
  ///
  /// In en, this message translates to:
  /// **'there'**
  String get dashboardFallbackName;

  /// No description provided for @reportActionSubtitle.
  ///
  /// In en, this message translates to:
  /// **'report'**
  String get reportActionSubtitle;

  /// No description provided for @analysisActionSubtitle.
  ///
  /// In en, this message translates to:
  /// **'analysis'**
  String get analysisActionSubtitle;

  /// No description provided for @alerts.
  ///
  /// In en, this message translates to:
  /// **'Alerts'**
  String get alerts;

  /// No description provided for @noAlertsYet.
  ///
  /// In en, this message translates to:
  /// **'No alerts yet'**
  String get noAlertsYet;

  /// No description provided for @youAreAllCaughtUp.
  ///
  /// In en, this message translates to:
  /// **'You\'re all caught up.'**
  String get youAreAllCaughtUp;

  /// No description provided for @unableToLoadAlerts.
  ///
  /// In en, this message translates to:
  /// **'Unable to load alerts'**
  String get unableToLoadAlerts;

  /// No description provided for @dismiss.
  ///
  /// In en, this message translates to:
  /// **'Dismiss'**
  String get dismiss;

  /// No description provided for @medium.
  ///
  /// In en, this message translates to:
  /// **'Medium'**
  String get medium;

  /// No description provided for @unread.
  ///
  /// In en, this message translates to:
  /// **'Unread'**
  String get unread;

  /// No description provided for @read.
  ///
  /// In en, this message translates to:
  /// **'Read'**
  String get read;

  /// No description provided for @viewReport.
  ///
  /// In en, this message translates to:
  /// **'View report'**
  String get viewReport;

  /// No description provided for @dismissed.
  ///
  /// In en, this message translates to:
  /// **'Dismissed'**
  String get dismissed;

  /// No description provided for @unknown.
  ///
  /// In en, this message translates to:
  /// **'Unknown'**
  String get unknown;

  /// No description provided for @alertActions.
  ///
  /// In en, this message translates to:
  /// **'Alert actions'**
  String get alertActions;

  /// No description provided for @dismissAlertQuestion.
  ///
  /// In en, this message translates to:
  /// **'Dismiss alert?'**
  String get dismissAlertQuestion;

  /// No description provided for @dismissAlertConfirmation.
  ///
  /// In en, this message translates to:
  /// **'This alert will no longer appear in your alerts list.'**
  String get dismissAlertConfirmation;

  /// No description provided for @unableToUpdateAlert.
  ///
  /// In en, this message translates to:
  /// **'Unable to update alert. Try again.'**
  String get unableToUpdateAlert;

  /// No description provided for @trends.
  ///
  /// In en, this message translates to:
  /// **'Trends'**
  String get trends;

  /// No description provided for @dashboardHealthTrends.
  ///
  /// In en, this message translates to:
  /// **'Health Trends'**
  String get dashboardHealthTrends;

  /// No description provided for @dashboardTrendsViewAll.
  ///
  /// In en, this message translates to:
  /// **'View All'**
  String get dashboardTrendsViewAll;

  /// No description provided for @dashboardTrendsEmptyTitle.
  ///
  /// In en, this message translates to:
  /// **'No trends available yet.'**
  String get dashboardTrendsEmptyTitle;

  /// No description provided for @dashboardTrendsEmptyExplanation.
  ///
  /// In en, this message translates to:
  /// **'Trends appear when multiple reports contain comparable results for the same biomarker.'**
  String get dashboardTrendsEmptyExplanation;

  /// No description provided for @trendViewTrends.
  ///
  /// In en, this message translates to:
  /// **'View Trends'**
  String get trendViewTrends;

  /// No description provided for @trendStable.
  ///
  /// In en, this message translates to:
  /// **'Stable'**
  String get trendStable;

  /// No description provided for @trendFluctuating.
  ///
  /// In en, this message translates to:
  /// **'Fluctuating'**
  String get trendFluctuating;

  /// No description provided for @trendNoTrendsYet.
  ///
  /// In en, this message translates to:
  /// **'No trends yet'**
  String get trendNoTrendsYet;

  /// No description provided for @trendEmptyExplanation.
  ///
  /// In en, this message translates to:
  /// **'Trends appear after repeated usable readings or reports over time. One report may not be enough.'**
  String get trendEmptyExplanation;

  /// No description provided for @trendUnableToLoad.
  ///
  /// In en, this message translates to:
  /// **'Unable to load trends'**
  String get trendUnableToLoad;

  /// No description provided for @trendNoLongerAvailable.
  ///
  /// In en, this message translates to:
  /// **'Trend no longer available'**
  String get trendNoLongerAvailable;

  /// No description provided for @trendTapChartPoint.
  ///
  /// In en, this message translates to:
  /// **'Tap a point to see its date and value.'**
  String get trendTapChartPoint;

  /// No description provided for @trendHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get trendHistory;

  /// No description provided for @heartHealthScore.
  ///
  /// In en, this message translates to:
  /// **'Health Score'**
  String get heartHealthScore;

  /// No description provided for @heartScoreDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'This estimate uses supported available factors. It is not a complete medical assessment or diagnosis and does not replace professional medical advice.'**
  String get heartScoreDisclaimer;

  /// No description provided for @heartScoreViewDetails.
  ///
  /// In en, this message translates to:
  /// **'View Details'**
  String get heartScoreViewDetails;

  /// No description provided for @heartScoreBreakdown.
  ///
  /// In en, this message translates to:
  /// **'Score breakdown'**
  String get heartScoreBreakdown;

  /// No description provided for @heartStatusGood.
  ///
  /// In en, this message translates to:
  /// **'No attention flagged'**
  String get heartStatusGood;

  /// No description provided for @heartStatusAttention.
  ///
  /// In en, this message translates to:
  /// **'Needs attention'**
  String get heartStatusAttention;

  /// No description provided for @heartStatusIncomplete.
  ///
  /// In en, this message translates to:
  /// **'Insufficient status data'**
  String get heartStatusIncomplete;

  /// No description provided for @heartStatusUnknown.
  ///
  /// In en, this message translates to:
  /// **'Status unavailable'**
  String get heartStatusUnknown;

  /// No description provided for @heartScoreBmi.
  ///
  /// In en, this message translates to:
  /// **'BMI'**
  String get heartScoreBmi;

  /// No description provided for @heartScoreLipids.
  ///
  /// In en, this message translates to:
  /// **'Blood Lipids'**
  String get heartScoreLipids;

  /// No description provided for @heartScoreGlucose.
  ///
  /// In en, this message translates to:
  /// **'Blood Glucose'**
  String get heartScoreGlucose;

  /// No description provided for @heartScoreUsed.
  ///
  /// In en, this message translates to:
  /// **'Included'**
  String get heartScoreUsed;

  /// No description provided for @heartScoreComponentUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Unavailable'**
  String get heartScoreComponentUnavailable;

  /// No description provided for @heartScoreReasonAge.
  ///
  /// In en, this message translates to:
  /// **'Available for adults aged 20 and over.'**
  String get heartScoreReasonAge;

  /// No description provided for @heartScoreReasonProfile.
  ///
  /// In en, this message translates to:
  /// **'Profile information needed for this factor.'**
  String get heartScoreReasonProfile;

  /// No description provided for @heartScoreReasonBmi.
  ///
  /// In en, this message translates to:
  /// **'The current BMI range is not used in this score.'**
  String get heartScoreReasonBmi;

  /// No description provided for @heartScoreReasonRecent.
  ///
  /// In en, this message translates to:
  /// **'No recent usable result is available for this factor.'**
  String get heartScoreReasonRecent;

  /// No description provided for @heartScoreReasonScorable.
  ///
  /// In en, this message translates to:
  /// **'The latest result cannot be used for this score.'**
  String get heartScoreReasonScorable;

  /// No description provided for @heartScoreReasonUnknown.
  ///
  /// In en, this message translates to:
  /// **'This factor is unavailable for the score.'**
  String get heartScoreReasonUnknown;

  /// No description provided for @heartScoreAttentionItems.
  ///
  /// In en, this message translates to:
  /// **'Items needing attention'**
  String get heartScoreAttentionItems;

  /// No description provided for @heartScoreReportAttention.
  ///
  /// In en, this message translates to:
  /// **'Report results needing attention'**
  String get heartScoreReportAttention;

  /// No description provided for @heartScoreEvidenceUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Evidence details unavailable'**
  String get heartScoreEvidenceUnavailable;

  /// No description provided for @heartScoreLatestSummary.
  ///
  /// In en, this message translates to:
  /// **'Latest summary'**
  String get heartScoreLatestSummary;

  /// No description provided for @heartScoreMissingInformation.
  ///
  /// In en, this message translates to:
  /// **'Missing information'**
  String get heartScoreMissingInformation;

  /// No description provided for @heartScoreViewProfile.
  ///
  /// In en, this message translates to:
  /// **'View profile'**
  String get heartScoreViewProfile;

  /// No description provided for @heartScoreError.
  ///
  /// In en, this message translates to:
  /// **'Unable to load Health Score'**
  String get heartScoreError;

  /// No description provided for @devicesHealthSources.
  ///
  /// In en, this message translates to:
  /// **'Health data sources'**
  String get devicesHealthSources;

  /// No description provided for @devicesHealthSourcesSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Connect a source to bring its readings into RepoCare.'**
  String get devicesHealthSourcesSubtitle;

  /// No description provided for @devicesInformationalNotice.
  ///
  /// In en, this message translates to:
  /// **'Device readings are informational and do not replace medical advice.'**
  String get devicesInformationalNotice;

  /// No description provided for @devicesSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Connect your health data sources so their readings appear in RepoCare'**
  String get devicesSubtitle;

  /// No description provided for @devicesConnectedCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 connected} other{{count} connected}}'**
  String devicesConnectedCount(int count);

  /// No description provided for @deviceStatusLineConnected.
  ///
  /// In en, this message translates to:
  /// **'Connected · last synced {time}'**
  String deviceStatusLineConnected(String time);

  /// No description provided for @deviceStatusLineNotSynced.
  ///
  /// In en, this message translates to:
  /// **'Connected · not synced yet'**
  String get deviceStatusLineNotSynced;

  /// No description provided for @deviceStatusLineReconnect.
  ///
  /// In en, this message translates to:
  /// **'Needs reconnecting'**
  String get deviceStatusLineReconnect;

  /// No description provided for @deviceStatusLineDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Disconnected · reconnect to sync again'**
  String get deviceStatusLineDisconnected;

  /// No description provided for @deviceProvidesGoogleHealth.
  ///
  /// In en, this message translates to:
  /// **'Heart rate, sleep, steps…'**
  String get deviceProvidesGoogleHealth;

  /// No description provided for @deviceProvidesRepoCareBand.
  ///
  /// In en, this message translates to:
  /// **'Heart rate, SpO₂, temperature'**
  String get deviceProvidesRepoCareBand;

  /// No description provided for @deviceProvidesGlucoseInsights.
  ///
  /// In en, this message translates to:
  /// **'Glucose readings'**
  String get deviceProvidesGlucoseInsights;

  /// No description provided for @deviceBandComingSoonLine.
  ///
  /// In en, this message translates to:
  /// **'Pairing arrives in a future update'**
  String get deviceBandComingSoonLine;

  /// No description provided for @unableToLoadDevices.
  ///
  /// In en, this message translates to:
  /// **'Unable to load device status.'**
  String get unableToLoadDevices;

  /// No description provided for @googleHealthTitle.
  ///
  /// In en, this message translates to:
  /// **'Google Health'**
  String get googleHealthTitle;

  /// No description provided for @googleHealthSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Fitbit'**
  String get googleHealthSubtitle;

  /// No description provided for @googleHealthDescription.
  ///
  /// In en, this message translates to:
  /// **'Sync supported health data from your Fitbit account.'**
  String get googleHealthDescription;

  /// No description provided for @repoCareBandTitle.
  ///
  /// In en, this message translates to:
  /// **'RepoCare Band'**
  String get repoCareBandTitle;

  /// No description provided for @repoCareBandSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Bluetooth'**
  String get repoCareBandSubtitle;

  /// No description provided for @repoCareBandDescription.
  ///
  /// In en, this message translates to:
  /// **'Connect the RepoCare wearable to see heart rate, an SpO₂ estimate, wrist skin temperature and a stress estimate.'**
  String get repoCareBandDescription;

  /// No description provided for @deviceStatusNotConnected.
  ///
  /// In en, this message translates to:
  /// **'Not connected'**
  String get deviceStatusNotConnected;

  /// No description provided for @deviceStatusConnected.
  ///
  /// In en, this message translates to:
  /// **'Connected'**
  String get deviceStatusConnected;

  /// No description provided for @deviceStatusSynced.
  ///
  /// In en, this message translates to:
  /// **'Synced'**
  String get deviceStatusSynced;

  /// No description provided for @deviceStatusDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Disconnected'**
  String get deviceStatusDisconnected;

  /// No description provided for @deviceStatusLowBattery.
  ///
  /// In en, this message translates to:
  /// **'Low battery'**
  String get deviceStatusLowBattery;

  /// No description provided for @deviceStatusUnknown.
  ///
  /// In en, this message translates to:
  /// **'Status unknown'**
  String get deviceStatusUnknown;

  /// No description provided for @deviceStatusUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Status unavailable'**
  String get deviceStatusUnavailable;

  /// No description provided for @deviceLastSynced.
  ///
  /// In en, this message translates to:
  /// **'Last synced {dateTime}'**
  String deviceLastSynced(String dateTime);

  /// No description provided for @deviceBatteryLevel.
  ///
  /// In en, this message translates to:
  /// **'Battery {level}%'**
  String deviceBatteryLevel(int level);

  /// No description provided for @deviceStatusChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking status…'**
  String get deviceStatusChecking;

  /// No description provided for @deviceDetailsProvides.
  ///
  /// In en, this message translates to:
  /// **'What it provides'**
  String get deviceDetailsProvides;

  /// No description provided for @deviceDetailsHowItWorks.
  ///
  /// In en, this message translates to:
  /// **'How it works'**
  String get deviceDetailsHowItWorks;

  /// No description provided for @deviceConnectionNotAvailableYet.
  ///
  /// In en, this message translates to:
  /// **'Connecting this source will be available in an upcoming update.'**
  String get deviceConnectionNotAvailableYet;

  /// No description provided for @deviceDataSteps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get deviceDataSteps;

  /// No description provided for @deviceDataSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get deviceDataSleep;

  /// No description provided for @deviceDataHeartRateVariability.
  ///
  /// In en, this message translates to:
  /// **'Heart Rate Variability'**
  String get deviceDataHeartRateVariability;

  /// No description provided for @deviceDataWristTemperature.
  ///
  /// In en, this message translates to:
  /// **'Wrist Temperature'**
  String get deviceDataWristTemperature;

  /// No description provided for @googleHealthAvailabilityNote.
  ///
  /// In en, this message translates to:
  /// **'Available data depends on your Fitbit device and Google account.'**
  String get googleHealthAvailabilityNote;

  /// No description provided for @googleHealthStep1.
  ///
  /// In en, this message translates to:
  /// **'Sign in with your Google account.'**
  String get googleHealthStep1;

  /// No description provided for @googleHealthStep2.
  ///
  /// In en, this message translates to:
  /// **'Choose which health data to share with RepoCare.'**
  String get googleHealthStep2;

  /// No description provided for @googleHealthStep3.
  ///
  /// In en, this message translates to:
  /// **'RepoCare syncs only the data you choose to share.'**
  String get googleHealthStep3;

  /// No description provided for @googleHealthConnect.
  ///
  /// In en, this message translates to:
  /// **'Connect Google Health'**
  String get googleHealthConnect;

  /// No description provided for @repoCareBandStep1.
  ///
  /// In en, this message translates to:
  /// **'Charge the band and turn on Bluetooth on your phone.'**
  String get repoCareBandStep1;

  /// No description provided for @repoCareBandStep2.
  ///
  /// In en, this message translates to:
  /// **'Tap Connect Band and allow Bluetooth access. No pairing in Settings is needed.'**
  String get repoCareBandStep2;

  /// No description provided for @repoCareBandStep3.
  ///
  /// In en, this message translates to:
  /// **'For heart rate and SpO₂, rest a fingertip lightly on the sensor and keep still.'**
  String get repoCareBandStep3;

  /// No description provided for @repoCareBandPair.
  ///
  /// In en, this message translates to:
  /// **'Connect Band'**
  String get repoCareBandPair;

  /// No description provided for @deviceStatusReconnectRequired.
  ///
  /// In en, this message translates to:
  /// **'Reconnect required'**
  String get deviceStatusReconnectRequired;

  /// No description provided for @googleHealthAccountTitle.
  ///
  /// In en, this message translates to:
  /// **'Google Health account'**
  String get googleHealthAccountTitle;

  /// No description provided for @googleHealthConnectedSince.
  ///
  /// In en, this message translates to:
  /// **'Connected since {date}'**
  String googleHealthConnectedSince(String date);

  /// No description provided for @googleHealthSharedWithRepoCare.
  ///
  /// In en, this message translates to:
  /// **'Shared with RepoCare'**
  String get googleHealthSharedWithRepoCare;

  /// No description provided for @googleHealthScopeActivity.
  ///
  /// In en, this message translates to:
  /// **'Activity & fitness'**
  String get googleHealthScopeActivity;

  /// No description provided for @googleHealthScopeHealthMetrics.
  ///
  /// In en, this message translates to:
  /// **'Health metrics'**
  String get googleHealthScopeHealthMetrics;

  /// No description provided for @googleHealthScopeSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get googleHealthScopeSleep;

  /// No description provided for @googleHealthProvenanceNote.
  ///
  /// In en, this message translates to:
  /// **'Data comes from your Fitbit through Google Health. Manual entries are labeled.'**
  String get googleHealthProvenanceNote;

  /// No description provided for @googleHealthSyncTitle.
  ///
  /// In en, this message translates to:
  /// **'Sync'**
  String get googleHealthSyncTitle;

  /// No description provided for @googleHealthNeverSynced.
  ///
  /// In en, this message translates to:
  /// **'Not synced yet'**
  String get googleHealthNeverSynced;

  /// No description provided for @googleHealthSyncUpToDate.
  ///
  /// In en, this message translates to:
  /// **'Up to date'**
  String get googleHealthSyncUpToDate;

  /// No description provided for @googleHealthSyncPartial.
  ///
  /// In en, this message translates to:
  /// **'Partly synced'**
  String get googleHealthSyncPartial;

  /// No description provided for @googleHealthSyncPartialHint.
  ///
  /// In en, this message translates to:
  /// **'Some data is still being synced. Sync again to continue.'**
  String get googleHealthSyncPartialHint;

  /// No description provided for @googleHealthSyncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get googleHealthSyncNow;

  /// No description provided for @googleHealthSyncDone.
  ///
  /// In en, this message translates to:
  /// **'Sync complete.'**
  String get googleHealthSyncDone;

  /// No description provided for @googleHealthSyncDonePartial.
  ///
  /// In en, this message translates to:
  /// **'Part of your data was synced. Sync again in a minute to continue.'**
  String get googleHealthSyncDonePartial;

  /// No description provided for @googleHealthSyncSkipped.
  ///
  /// In en, this message translates to:
  /// **'Already up to date.'**
  String get googleHealthSyncSkipped;

  /// No description provided for @googleHealthSyncThrottled.
  ///
  /// In en, this message translates to:
  /// **'Please wait {seconds} seconds before syncing again.'**
  String googleHealthSyncThrottled(int seconds);

  /// No description provided for @googleHealthSyncThrottledShort.
  ///
  /// In en, this message translates to:
  /// **'Please wait a moment before syncing again.'**
  String get googleHealthSyncThrottledShort;

  /// No description provided for @googleHealthSyncInProgress.
  ///
  /// In en, this message translates to:
  /// **'A sync is already running. Try again shortly.'**
  String get googleHealthSyncInProgress;

  /// No description provided for @googleHealthSyncProviderUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Google Health is temporarily unavailable. Please try again later.'**
  String get googleHealthSyncProviderUnavailable;

  /// No description provided for @googleHealthSyncNetworkError.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reach RepoCare. Check your connection and try again.'**
  String get googleHealthSyncNetworkError;

  /// No description provided for @googleHealthSyncFailed.
  ///
  /// In en, this message translates to:
  /// **'Sync failed. Please try again.'**
  String get googleHealthSyncFailed;

  /// No description provided for @googleHealthReconnectNotice.
  ///
  /// In en, this message translates to:
  /// **'Google Health access has expired or was removed. Reconnect to continue syncing.'**
  String get googleHealthReconnectNotice;

  /// No description provided for @googleHealthYourData.
  ///
  /// In en, this message translates to:
  /// **'Your health data'**
  String get googleHealthYourData;

  /// No description provided for @googleHealthNoDataYet.
  ///
  /// In en, this message translates to:
  /// **'No health data has been synced yet. Tap Sync now to bring in your Fitbit data.'**
  String get googleHealthNoDataYet;

  /// No description provided for @googleHealthOtherData.
  ///
  /// In en, this message translates to:
  /// **'Other data types'**
  String get googleHealthOtherData;

  /// No description provided for @googleHealthValueUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t load the latest value'**
  String get googleHealthValueUnavailable;

  /// No description provided for @googleHealthNoRecentValue.
  ///
  /// In en, this message translates to:
  /// **'No recent value. Sync to update.'**
  String get googleHealthNoRecentValue;

  /// No description provided for @googleHealthAvailabilityNoData.
  ///
  /// In en, this message translates to:
  /// **'No data yet'**
  String get googleHealthAvailabilityNoData;

  /// No description provided for @googleHealthAvailabilityUnknown.
  ///
  /// In en, this message translates to:
  /// **'Not synced yet'**
  String get googleHealthAvailabilityUnknown;

  /// No description provided for @googleHealthAvailabilityNotGranted.
  ///
  /// In en, this message translates to:
  /// **'Not shared'**
  String get googleHealthAvailabilityNotGranted;

  /// No description provided for @googleHealthAvailabilityUnsupported.
  ///
  /// In en, this message translates to:
  /// **'Not supported'**
  String get googleHealthAvailabilityUnsupported;

  /// No description provided for @googleHealthAvailabilityError.
  ///
  /// In en, this message translates to:
  /// **'Sync error'**
  String get googleHealthAvailabilityError;

  /// No description provided for @healthOriginWearable.
  ///
  /// In en, this message translates to:
  /// **'Wearable'**
  String get healthOriginWearable;

  /// No description provided for @healthOriginManual.
  ///
  /// In en, this message translates to:
  /// **'Manual entry'**
  String get healthOriginManual;

  /// No description provided for @healthOriginPhone.
  ///
  /// In en, this message translates to:
  /// **'Phone'**
  String get healthOriginPhone;

  /// No description provided for @healthOriginGoogleHealth.
  ///
  /// In en, this message translates to:
  /// **'Google Health'**
  String get healthOriginGoogleHealth;

  /// No description provided for @googleHealthToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get googleHealthToday;

  /// No description provided for @googleHealthYesterday.
  ///
  /// In en, this message translates to:
  /// **'Yesterday'**
  String get googleHealthYesterday;

  /// No description provided for @googleHealthDayAtTime.
  ///
  /// In en, this message translates to:
  /// **'{day}, {time}'**
  String googleHealthDayAtTime(String day, String time);

  /// No description provided for @googleHealthHourlyAverage.
  ///
  /// In en, this message translates to:
  /// **'Hourly average'**
  String get googleHealthHourlyAverage;

  /// No description provided for @googleHealthDuration.
  ///
  /// In en, this message translates to:
  /// **'{hours} h {minutes} min'**
  String googleHealthDuration(int hours, int minutes);

  /// No description provided for @googleHealthDurationMinutes.
  ///
  /// In en, this message translates to:
  /// **'{minutes} min'**
  String googleHealthDurationMinutes(int minutes);

  /// No description provided for @googleHealthMetricSteps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get googleHealthMetricSteps;

  /// No description provided for @googleHealthMetricDistance.
  ///
  /// In en, this message translates to:
  /// **'Distance'**
  String get googleHealthMetricDistance;

  /// No description provided for @googleHealthMetricActiveZoneMinutes.
  ///
  /// In en, this message translates to:
  /// **'Active Zone Minutes'**
  String get googleHealthMetricActiveZoneMinutes;

  /// No description provided for @googleHealthMetricActiveMinutes.
  ///
  /// In en, this message translates to:
  /// **'Active minutes'**
  String get googleHealthMetricActiveMinutes;

  /// No description provided for @googleHealthMetricTotalCalories.
  ///
  /// In en, this message translates to:
  /// **'Calories burned'**
  String get googleHealthMetricTotalCalories;

  /// No description provided for @googleHealthMetricActiveCalories.
  ///
  /// In en, this message translates to:
  /// **'Active calories'**
  String get googleHealthMetricActiveCalories;

  /// No description provided for @googleHealthMetricFloors.
  ///
  /// In en, this message translates to:
  /// **'Floors'**
  String get googleHealthMetricFloors;

  /// No description provided for @googleHealthMetricElevationGain.
  ///
  /// In en, this message translates to:
  /// **'Elevation gain'**
  String get googleHealthMetricElevationGain;

  /// No description provided for @googleHealthMetricExercise.
  ///
  /// In en, this message translates to:
  /// **'Exercise'**
  String get googleHealthMetricExercise;

  /// No description provided for @googleHealthMetricHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Heart rate'**
  String get googleHealthMetricHeartRate;

  /// No description provided for @googleHealthMetricRestingHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Resting heart rate'**
  String get googleHealthMetricRestingHeartRate;

  /// No description provided for @googleHealthMetricHrv.
  ///
  /// In en, this message translates to:
  /// **'Heart rate variability'**
  String get googleHealthMetricHrv;

  /// No description provided for @googleHealthMetricSpo2.
  ///
  /// In en, this message translates to:
  /// **'Blood oxygen (SpO₂)'**
  String get googleHealthMetricSpo2;

  /// No description provided for @googleHealthMetricRespiratoryRate.
  ///
  /// In en, this message translates to:
  /// **'Breathing rate'**
  String get googleHealthMetricRespiratoryRate;

  /// No description provided for @googleHealthMetricVo2Max.
  ///
  /// In en, this message translates to:
  /// **'Cardio fitness (VO₂ max)'**
  String get googleHealthMetricVo2Max;

  /// No description provided for @googleHealthMetricSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get googleHealthMetricSleep;

  /// No description provided for @googleHealthMetricSleepTemperature.
  ///
  /// In en, this message translates to:
  /// **'Nightly temperature'**
  String get googleHealthMetricSleepTemperature;

  /// No description provided for @googleHealthMetricWeight.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get googleHealthMetricWeight;

  /// No description provided for @googleHealthMetricBodyFat.
  ///
  /// In en, this message translates to:
  /// **'Body fat'**
  String get googleHealthMetricBodyFat;

  /// No description provided for @googleHealthMetricHeight.
  ///
  /// In en, this message translates to:
  /// **'Height'**
  String get googleHealthMetricHeight;

  /// No description provided for @googleHealthMetricCoreTemperature.
  ///
  /// In en, this message translates to:
  /// **'Body temperature'**
  String get googleHealthMetricCoreTemperature;

  /// No description provided for @googleHealthMetricGlucose.
  ///
  /// In en, this message translates to:
  /// **'Blood glucose'**
  String get googleHealthMetricGlucose;

  /// No description provided for @unitSteps.
  ///
  /// In en, this message translates to:
  /// **'steps'**
  String get unitSteps;

  /// No description provided for @unitKilometers.
  ///
  /// In en, this message translates to:
  /// **'km'**
  String get unitKilometers;

  /// No description provided for @unitMinutes.
  ///
  /// In en, this message translates to:
  /// **'min'**
  String get unitMinutes;

  /// No description provided for @unitKilocalories.
  ///
  /// In en, this message translates to:
  /// **'kcal'**
  String get unitKilocalories;

  /// No description provided for @unitFloors.
  ///
  /// In en, this message translates to:
  /// **'floors'**
  String get unitFloors;

  /// No description provided for @unitMeters.
  ///
  /// In en, this message translates to:
  /// **'m'**
  String get unitMeters;

  /// No description provided for @unitMilliseconds.
  ///
  /// In en, this message translates to:
  /// **'ms'**
  String get unitMilliseconds;

  /// No description provided for @unitPercent.
  ///
  /// In en, this message translates to:
  /// **'%'**
  String get unitPercent;

  /// No description provided for @unitBreathsPerMinute.
  ///
  /// In en, this message translates to:
  /// **'breaths/min'**
  String get unitBreathsPerMinute;

  /// No description provided for @unitCelsius.
  ///
  /// In en, this message translates to:
  /// **'°C'**
  String get unitCelsius;

  /// No description provided for @unitVo2Max.
  ///
  /// In en, this message translates to:
  /// **'ml/kg/min'**
  String get unitVo2Max;

  /// No description provided for @unitKilograms.
  ///
  /// In en, this message translates to:
  /// **'kg'**
  String get unitKilograms;

  /// No description provided for @unitCentimeters.
  ///
  /// In en, this message translates to:
  /// **'cm'**
  String get unitCentimeters;

  /// No description provided for @googleHealthConnectingHint.
  ///
  /// In en, this message translates to:
  /// **'Finish connecting in your browser, then return to RepoCare.'**
  String get googleHealthConnectingHint;

  /// No description provided for @googleHealthNoticeConnected.
  ///
  /// In en, this message translates to:
  /// **'Google Health connected.'**
  String get googleHealthNoticeConnected;

  /// No description provided for @googleHealthNoticeDenied.
  ///
  /// In en, this message translates to:
  /// **'Authorization was cancelled. You can connect at any time.'**
  String get googleHealthNoticeDenied;

  /// No description provided for @googleHealthNoticeAccountNotLinked.
  ///
  /// In en, this message translates to:
  /// **'This Google account isn\'t set up for Google Health yet. Set up your Fitbit in the Fitbit app, then try again.'**
  String get googleHealthNoticeAccountNotLinked;

  /// No description provided for @googleHealthNoticeAlreadyLinked.
  ///
  /// In en, this message translates to:
  /// **'This Google Health account is already connected to another RepoCare account.'**
  String get googleHealthNoticeAlreadyLinked;

  /// No description provided for @googleHealthNoticeInsufficientScope.
  ///
  /// In en, this message translates to:
  /// **'No health data was shared. Connect again and allow access to your health data.'**
  String get googleHealthNoticeInsufficientScope;

  /// No description provided for @googleHealthNoticeInvalidState.
  ///
  /// In en, this message translates to:
  /// **'The connection request expired. Please try again.'**
  String get googleHealthNoticeInvalidState;

  /// No description provided for @googleHealthNoticeConnectFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t connect Google Health. Please try again.'**
  String get googleHealthNoticeConnectFailed;

  /// No description provided for @googleHealthNoticeBrowserUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t open the browser. Please try again.'**
  String get googleHealthNoticeBrowserUnavailable;

  /// No description provided for @googleHealthNoticeSessionExpired.
  ///
  /// In en, this message translates to:
  /// **'Your session has expired. Sign out and sign in again, then try again.'**
  String get googleHealthNoticeSessionExpired;

  /// No description provided for @googleHealthNoticeDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Google Health disconnected. Your synced data was kept in RepoCare.'**
  String get googleHealthNoticeDisconnected;

  /// No description provided for @googleHealthNoticeDisconnectFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t disconnect Google Health. Please try again.'**
  String get googleHealthNoticeDisconnectFailed;

  /// No description provided for @googleHealthDisconnect.
  ///
  /// In en, this message translates to:
  /// **'Disconnect'**
  String get googleHealthDisconnect;

  /// No description provided for @googleHealthDisconnectTitle.
  ///
  /// In en, this message translates to:
  /// **'Disconnect Google Health?'**
  String get googleHealthDisconnectTitle;

  /// No description provided for @googleHealthDisconnectMessage.
  ///
  /// In en, this message translates to:
  /// **'RepoCare will stop syncing and remove its access to your Google Health data. Health data already synced stays in RepoCare.'**
  String get googleHealthDisconnectMessage;

  /// No description provided for @googleHealthReconnect.
  ///
  /// In en, this message translates to:
  /// **'Reconnect Google Health'**
  String get googleHealthReconnect;

  /// No description provided for @chatSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Your health data and trusted medical knowledge'**
  String get chatSubtitle;

  /// No description provided for @chatNew.
  ///
  /// In en, this message translates to:
  /// **'New chat'**
  String get chatNew;

  /// No description provided for @chatHistory.
  ///
  /// In en, this message translates to:
  /// **'Chat history'**
  String get chatHistory;

  /// No description provided for @chatHistorySubtitle.
  ///
  /// In en, this message translates to:
  /// **'Your previous conversations with RepoCare'**
  String get chatHistorySubtitle;

  /// No description provided for @chatConversationCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =0{No conversations} =1{1 conversation} other{{count} conversations}}'**
  String chatConversationCount(int count);

  /// No description provided for @chatTimestampToday.
  ///
  /// In en, this message translates to:
  /// **'Today, {time}'**
  String chatTimestampToday(String time);

  /// No description provided for @chatTimestampYesterday.
  ///
  /// In en, this message translates to:
  /// **'Yesterday, {time}'**
  String chatTimestampYesterday(String time);

  /// No description provided for @chatDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete conversation'**
  String get chatDelete;

  /// No description provided for @chatConfirmDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete this conversation permanently?'**
  String get chatConfirmDelete;

  /// No description provided for @chatDeleteFailed.
  ///
  /// In en, this message translates to:
  /// **'Could not delete the conversation.'**
  String get chatDeleteFailed;

  /// No description provided for @chatSend.
  ///
  /// In en, this message translates to:
  /// **'Send'**
  String get chatSend;

  /// No description provided for @chatTyping.
  ///
  /// In en, this message translates to:
  /// **'RepoCare is preparing a response...'**
  String get chatTyping;

  /// No description provided for @chatPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Ask about your health data...'**
  String get chatPlaceholder;

  /// No description provided for @chatEmpty.
  ///
  /// In en, this message translates to:
  /// **'What would you like to ask?'**
  String get chatEmpty;

  /// No description provided for @chatNoHistory.
  ///
  /// In en, this message translates to:
  /// **'No previous conversations yet.'**
  String get chatNoHistory;

  /// No description provided for @chatHistoryError.
  ///
  /// In en, this message translates to:
  /// **'Could not load conversations.'**
  String get chatHistoryError;

  /// No description provided for @chatUntitled.
  ///
  /// In en, this message translates to:
  /// **'New chat'**
  String get chatUntitled;

  /// No description provided for @chatSources.
  ///
  /// In en, this message translates to:
  /// **'Sources from your data'**
  String get chatSources;

  /// No description provided for @chatSuggested.
  ///
  /// In en, this message translates to:
  /// **'Try asking'**
  String get chatSuggested;

  /// No description provided for @chatSuggestionReport.
  ///
  /// In en, this message translates to:
  /// **'Explain my latest report'**
  String get chatSuggestionReport;

  /// No description provided for @chatSuggestionScore.
  ///
  /// In en, this message translates to:
  /// **'What does my Health Score mean?'**
  String get chatSuggestionScore;

  /// No description provided for @chatCharacters.
  ///
  /// In en, this message translates to:
  /// **'Characters'**
  String get chatCharacters;

  /// No description provided for @chatCheckStatus.
  ///
  /// In en, this message translates to:
  /// **'Check conversation status'**
  String get chatCheckStatus;

  /// No description provided for @chatAuthError.
  ///
  /// In en, this message translates to:
  /// **'Your session expired. Please sign in again.'**
  String get chatAuthError;

  /// No description provided for @chatMissing.
  ///
  /// In en, this message translates to:
  /// **'This conversation is no longer available.'**
  String get chatMissing;

  /// No description provided for @chatValidation.
  ///
  /// In en, this message translates to:
  /// **'Please review your question and try again.'**
  String get chatValidation;

  /// No description provided for @chatCapacity.
  ///
  /// In en, this message translates to:
  /// **'This conversation is full. Start a new chat.'**
  String get chatCapacity;

  /// No description provided for @chatGenerationError.
  ///
  /// In en, this message translates to:
  /// **'RepoCare could not generate a response. Please try again.'**
  String get chatGenerationError;

  /// No description provided for @chatTimeout.
  ///
  /// In en, this message translates to:
  /// **'The response is taking longer than expected. Check the conversation before trying again.'**
  String get chatTimeout;

  /// No description provided for @chatNetworkError.
  ///
  /// In en, this message translates to:
  /// **'Connection lost. Check the conversation before trying again.'**
  String get chatNetworkError;

  /// No description provided for @chatUnknownError.
  ///
  /// In en, this message translates to:
  /// **'Something went wrong. Your question is saved here for recovery.'**
  String get chatUnknownError;

  /// No description provided for @chatDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'Educational information only. For medical advice, consult a clinician.'**
  String get chatDisclaimer;

  /// No description provided for @chatBiomarkerHighQuestion.
  ///
  /// In en, this message translates to:
  /// **'What does my high {biomarker} result mean?'**
  String chatBiomarkerHighQuestion(String biomarker);

  /// No description provided for @chatBiomarkerLowQuestion.
  ///
  /// In en, this message translates to:
  /// **'What does my low {biomarker} result mean?'**
  String chatBiomarkerLowQuestion(String biomarker);

  /// No description provided for @chatBiomarkerResultQuestion.
  ///
  /// In en, this message translates to:
  /// **'What does my {biomarker} result mean?'**
  String chatBiomarkerResultQuestion(String biomarker);

  /// No description provided for @chatReportQuestion.
  ///
  /// In en, this message translates to:
  /// **'Please explain the insights in this medical report in more detail.'**
  String get chatReportQuestion;

  /// No description provided for @chatGreeting.
  ///
  /// In en, this message translates to:
  /// **'Hi {name},\nhow can I help you today?'**
  String chatGreeting(String name);

  /// No description provided for @chatGreetingNoName.
  ///
  /// In en, this message translates to:
  /// **'Hi there,\nhow can I help you today?'**
  String get chatGreetingNoName;

  /// No description provided for @chatCapabilityReports.
  ///
  /// In en, this message translates to:
  /// **'Your reports'**
  String get chatCapabilityReports;

  /// No description provided for @chatCapabilityReadings.
  ///
  /// In en, this message translates to:
  /// **'Your readings'**
  String get chatCapabilityReadings;

  /// No description provided for @chatCapabilitySources.
  ///
  /// In en, this message translates to:
  /// **'Trusted sources'**
  String get chatCapabilitySources;

  /// No description provided for @chatSuggestionMeal.
  ///
  /// In en, this message translates to:
  /// **'What do you think of my last meal?'**
  String get chatSuggestionMeal;

  /// No description provided for @chatSuggestionHeartRate.
  ///
  /// In en, this message translates to:
  /// **'How have my heart rate readings been?'**
  String get chatSuggestionHeartRate;

  /// No description provided for @chatReportName.
  ///
  /// In en, this message translates to:
  /// **'Report {name}'**
  String chatReportName(String name);

  /// No description provided for @chatHintReportGeneric.
  ///
  /// In en, this message translates to:
  /// **'Your uploaded reports'**
  String get chatHintReportGeneric;

  /// No description provided for @chatHintScore.
  ///
  /// In en, this message translates to:
  /// **'Heart health · {score} of 100'**
  String chatHintScore(int score);

  /// No description provided for @chatHintScoreGeneric.
  ///
  /// In en, this message translates to:
  /// **'Heart health'**
  String get chatHintScoreGeneric;

  /// No description provided for @chatHintMeal.
  ///
  /// In en, this message translates to:
  /// **'Last meal ≈ {calories} kcal'**
  String chatHintMeal(int calories);

  /// No description provided for @chatHintMealGeneric.
  ///
  /// In en, this message translates to:
  /// **'From your meal analyses'**
  String get chatHintMealGeneric;

  /// No description provided for @chatHintHeartRate.
  ///
  /// In en, this message translates to:
  /// **'From your wearable readings'**
  String get chatHintHeartRate;

  /// No description provided for @chatContextBasedOn.
  ///
  /// In en, this message translates to:
  /// **'Based on {label}'**
  String chatContextBasedOn(String label);

  /// No description provided for @chatContextBasedOnReport.
  ///
  /// In en, this message translates to:
  /// **'Based on report {name}'**
  String chatContextBasedOnReport(String name);

  /// No description provided for @chatContextReportGeneric.
  ///
  /// In en, this message translates to:
  /// **'Based on your report'**
  String get chatContextReportGeneric;

  /// No description provided for @chatCopyReply.
  ///
  /// In en, this message translates to:
  /// **'Copy reply'**
  String get chatCopyReply;

  /// No description provided for @chatReplyCopied.
  ///
  /// In en, this message translates to:
  /// **'Reply copied'**
  String get chatReplyCopied;

  /// No description provided for @chatFollowUpSimpler.
  ///
  /// In en, this message translates to:
  /// **'Explain it more simply'**
  String get chatFollowUpSimpler;

  /// No description provided for @chatFollowUpDoctor.
  ///
  /// In en, this message translates to:
  /// **'What should I ask my doctor?'**
  String get chatFollowUpDoctor;

  /// No description provided for @chatHistoryToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get chatHistoryToday;

  /// No description provided for @chatHistoryYesterday.
  ///
  /// In en, this message translates to:
  /// **'Yesterday'**
  String get chatHistoryYesterday;

  /// No description provided for @chatHistoryPrevious7Days.
  ///
  /// In en, this message translates to:
  /// **'Previous 7 days'**
  String get chatHistoryPrevious7Days;

  /// No description provided for @chatStartChat.
  ///
  /// In en, this message translates to:
  /// **'Start a chat'**
  String get chatStartChat;

  /// No description provided for @relativeMinutesAgo.
  ///
  /// In en, this message translates to:
  /// **'{minutes, plural, =0{Just now} =1{1 minute ago} other{{minutes} minutes ago}}'**
  String relativeMinutesAgo(int minutes);

  /// No description provided for @relativeHoursAgo.
  ///
  /// In en, this message translates to:
  /// **'{hours, plural, =1{1 hour ago} other{{hours} hours ago}}'**
  String relativeHoursAgo(int hours);

  /// No description provided for @aboutThisTest.
  ///
  /// In en, this message translates to:
  /// **'About this test'**
  String get aboutThisTest;

  /// No description provided for @whatYourResultMayMean.
  ///
  /// In en, this message translates to:
  /// **'What your result may mean'**
  String get whatYourResultMayMean;

  /// No description provided for @mealExample.
  ///
  /// In en, this message translates to:
  /// **'Example'**
  String get mealExample;

  /// No description provided for @mealPhotoTip.
  ///
  /// In en, this message translates to:
  /// **'Photograph your meal from above for better results.'**
  String get mealPhotoTip;

  /// No description provided for @mealTakePhoto.
  ///
  /// In en, this message translates to:
  /// **'Take a photo'**
  String get mealTakePhoto;

  /// No description provided for @mealChooseLibrary.
  ///
  /// In en, this message translates to:
  /// **'Choose from library'**
  String get mealChooseLibrary;

  /// No description provided for @mealRecent.
  ///
  /// In en, this message translates to:
  /// **'Recent meals'**
  String get mealRecent;

  /// No description provided for @mealNoHistory.
  ///
  /// In en, this message translates to:
  /// **'No meals analyzed yet.'**
  String get mealNoHistory;

  /// No description provided for @mealNoHistoryHint.
  ///
  /// In en, this message translates to:
  /// **'Take a photo to analyze your first meal.'**
  String get mealNoHistoryHint;

  /// No description provided for @mealHistoryError.
  ///
  /// In en, this message translates to:
  /// **'Could not load recent meals.'**
  String get mealHistoryError;

  /// No description provided for @mealChange.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get mealChange;

  /// No description provided for @mealPhotoReady.
  ///
  /// In en, this message translates to:
  /// **'Photo ready for analysis'**
  String get mealPhotoReady;

  /// No description provided for @mealNameOptional.
  ///
  /// In en, this message translates to:
  /// **'Meal name · Optional'**
  String get mealNameOptional;

  /// No description provided for @mealNameHint.
  ///
  /// In en, this message translates to:
  /// **'e.g. Lunch bowl'**
  String get mealNameHint;

  /// No description provided for @mealNotesOptional.
  ///
  /// In en, this message translates to:
  /// **'Notes · Optional'**
  String get mealNotesOptional;

  /// No description provided for @mealNotesHint.
  ///
  /// In en, this message translates to:
  /// **'Anything to add about this meal'**
  String get mealNotesHint;

  /// No description provided for @mealAnalyze.
  ///
  /// In en, this message translates to:
  /// **'Analyze meal'**
  String get mealAnalyze;

  /// No description provided for @mealAnalyzing.
  ///
  /// In en, this message translates to:
  /// **'Analyzing your meal…'**
  String get mealAnalyzing;

  /// No description provided for @mealComplete.
  ///
  /// In en, this message translates to:
  /// **'Analysis complete'**
  String get mealComplete;

  /// No description provided for @mealFailed.
  ///
  /// In en, this message translates to:
  /// **'Analysis failed'**
  String get mealFailed;

  /// No description provided for @mealFailedHint.
  ///
  /// In en, this message translates to:
  /// **'This photo could not be analyzed. You can try a new photo.'**
  String get mealFailedHint;

  /// No description provided for @mealCalories.
  ///
  /// In en, this message translates to:
  /// **'Estimated calories'**
  String get mealCalories;

  /// No description provided for @mealUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Unavailable'**
  String get mealUnavailable;

  /// No description provided for @mealEstimateNote.
  ///
  /// In en, this message translates to:
  /// **'An estimate — actual values may vary.'**
  String get mealEstimateNote;

  /// No description provided for @mealFoods.
  ///
  /// In en, this message translates to:
  /// **'Detected foods'**
  String get mealFoods;

  /// No description provided for @mealNoFoods.
  ///
  /// In en, this message translates to:
  /// **'No foods were identified.'**
  String get mealNoFoods;

  /// No description provided for @mealFoodNote.
  ///
  /// In en, this message translates to:
  /// **'Food identification is approximate.'**
  String get mealFoodNote;

  /// No description provided for @mealNutrition.
  ///
  /// In en, this message translates to:
  /// **'RepoCare\'s nutrition take'**
  String get mealNutrition;

  /// No description provided for @mealNoSummary.
  ///
  /// In en, this message translates to:
  /// **'No nutrition overview is available.'**
  String get mealNoSummary;

  /// No description provided for @mealDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'Nutrition information is estimated and is not medical advice.'**
  String get mealDisclaimer;

  /// No description provided for @mealNew.
  ///
  /// In en, this message translates to:
  /// **'New meal'**
  String get mealNew;

  /// No description provided for @mealDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get mealDone;

  /// No description provided for @mealSavedPhotoUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Photos aren’t shown for saved analyses.'**
  String get mealSavedPhotoUnavailable;

  /// No description provided for @mealDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete analysis'**
  String get mealDelete;

  /// No description provided for @mealDeleteQuestion.
  ///
  /// In en, this message translates to:
  /// **'Delete this analysis?'**
  String get mealDeleteQuestion;

  /// No description provided for @mealDeleteHint.
  ///
  /// In en, this message translates to:
  /// **'This saved analysis will be permanently deleted.'**
  String get mealDeleteHint;

  /// No description provided for @mealDeleteFailed.
  ///
  /// In en, this message translates to:
  /// **'Could not delete the analysis. Please try again.'**
  String get mealDeleteFailed;

  /// No description provided for @mealNotFound.
  ///
  /// In en, this message translates to:
  /// **'This analysis is unavailable or you don\'t have access.'**
  String get mealNotFound;

  /// No description provided for @mealImageMissing.
  ///
  /// In en, this message translates to:
  /// **'Choose a meal photo first.'**
  String get mealImageMissing;

  /// No description provided for @mealImageEmpty.
  ///
  /// In en, this message translates to:
  /// **'The selected photo is empty. Choose another photo.'**
  String get mealImageEmpty;

  /// No description provided for @mealImageTooLarge.
  ///
  /// In en, this message translates to:
  /// **'The photo is over 5 MB. Choose a smaller photo.'**
  String get mealImageTooLarge;

  /// No description provided for @mealImageUnsupported.
  ///
  /// In en, this message translates to:
  /// **'Choose a JPEG, PNG, or WebP photo.'**
  String get mealImageUnsupported;

  /// No description provided for @mealImageUnreadable.
  ///
  /// In en, this message translates to:
  /// **'The photo could not be read. Choose another photo.'**
  String get mealImageUnreadable;

  /// No description provided for @mealPickerError.
  ///
  /// In en, this message translates to:
  /// **'Could not open the camera or photo library.'**
  String get mealPickerError;

  /// No description provided for @mealUploadError.
  ///
  /// In en, this message translates to:
  /// **'Could not analyze this meal. Please try again.'**
  String get mealUploadError;

  /// No description provided for @mealUploadUncertain.
  ///
  /// In en, this message translates to:
  /// **'The connection ended before we could confirm the result. Check recent meals before choosing to try again.'**
  String get mealUploadUncertain;

  /// No description provided for @mealLoginRequired.
  ///
  /// In en, this message translates to:
  /// **'Sign in to view meal analyses.'**
  String get mealLoginRequired;

  /// No description provided for @mealItems.
  ///
  /// In en, this message translates to:
  /// **'items'**
  String get mealItems;

  /// No description provided for @mealAttention.
  ///
  /// In en, this message translates to:
  /// **'Attention'**
  String get mealAttention;

  /// No description provided for @mealNotesTitle.
  ///
  /// In en, this message translates to:
  /// **'Meal notes'**
  String get mealNotesTitle;

  /// No description provided for @mealNoteSource.
  ///
  /// In en, this message translates to:
  /// **'Source'**
  String get mealNoteSource;

  /// No description provided for @mealCategorySUGARY_DRINK.
  ///
  /// In en, this message translates to:
  /// **'Sugary drink'**
  String get mealCategorySUGARY_DRINK;

  /// No description provided for @mealCategorySWEETS_DESSERT.
  ///
  /// In en, this message translates to:
  /// **'Sweets and dessert'**
  String get mealCategorySWEETS_DESSERT;

  /// No description provided for @mealCategoryDATES.
  ///
  /// In en, this message translates to:
  /// **'Dates'**
  String get mealCategoryDATES;

  /// No description provided for @mealCategoryFRIED_FOOD.
  ///
  /// In en, this message translates to:
  /// **'Fried food'**
  String get mealCategoryFRIED_FOOD;

  /// No description provided for @mealCategoryPROCESSED_MEAT.
  ///
  /// In en, this message translates to:
  /// **'Processed meat'**
  String get mealCategoryPROCESSED_MEAT;

  /// No description provided for @mealCategoryRED_MEAT.
  ///
  /// In en, this message translates to:
  /// **'Red meat'**
  String get mealCategoryRED_MEAT;

  /// No description provided for @mealCategoryPOULTRY.
  ///
  /// In en, this message translates to:
  /// **'Poultry'**
  String get mealCategoryPOULTRY;

  /// No description provided for @mealCategoryFISH_SEAFOOD.
  ///
  /// In en, this message translates to:
  /// **'Fish and seafood'**
  String get mealCategoryFISH_SEAFOOD;

  /// No description provided for @mealCategoryEGGS.
  ///
  /// In en, this message translates to:
  /// **'Eggs'**
  String get mealCategoryEGGS;

  /// No description provided for @mealCategoryDAIRY.
  ///
  /// In en, this message translates to:
  /// **'Dairy'**
  String get mealCategoryDAIRY;

  /// No description provided for @mealCategoryWHITE_RICE_REFINED_GRAINS.
  ///
  /// In en, this message translates to:
  /// **'White rice and refined grains'**
  String get mealCategoryWHITE_RICE_REFINED_GRAINS;

  /// No description provided for @mealCategoryWHOLE_GRAINS.
  ///
  /// In en, this message translates to:
  /// **'Whole grains'**
  String get mealCategoryWHOLE_GRAINS;

  /// No description provided for @mealCategoryBREAD.
  ///
  /// In en, this message translates to:
  /// **'Bread'**
  String get mealCategoryBREAD;

  /// No description provided for @mealCategoryLEGUMES.
  ///
  /// In en, this message translates to:
  /// **'Legumes'**
  String get mealCategoryLEGUMES;

  /// No description provided for @mealCategoryVEGETABLES.
  ///
  /// In en, this message translates to:
  /// **'Vegetables'**
  String get mealCategoryVEGETABLES;

  /// No description provided for @mealCategoryFRUIT.
  ///
  /// In en, this message translates to:
  /// **'Fruit'**
  String get mealCategoryFRUIT;

  /// No description provided for @mealCategoryNUTS_SEEDS.
  ///
  /// In en, this message translates to:
  /// **'Nuts and seeds'**
  String get mealCategoryNUTS_SEEDS;

  /// No description provided for @mealCategorySALTY_SNACKS.
  ///
  /// In en, this message translates to:
  /// **'Salty snacks'**
  String get mealCategorySALTY_SNACKS;

  /// No description provided for @mealCategoryFAST_FOOD.
  ///
  /// In en, this message translates to:
  /// **'Fast food'**
  String get mealCategoryFAST_FOOD;

  /// No description provided for @mealCategoryUNSWEETENED_DRINK.
  ///
  /// In en, this message translates to:
  /// **'Unsweetened drink'**
  String get mealCategoryUNSWEETENED_DRINK;

  /// No description provided for @mealCategoryOTHER.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get mealCategoryOTHER;

  /// No description provided for @mealRateLimited.
  ///
  /// In en, this message translates to:
  /// **'Analysis limit reached. Try again later.'**
  String get mealRateLimited;

  /// No description provided for @mealRetryMinutes.
  ///
  /// In en, this message translates to:
  /// **'Analysis limit reached. Try again in {minutes} minutes.'**
  String mealRetryMinutes(int minutes);

  /// No description provided for @mealRetryMinute.
  ///
  /// In en, this message translates to:
  /// **'Analysis limit reached. Try again in 1 minute.'**
  String get mealRetryMinute;

  /// No description provided for @validationNameTooLong.
  ///
  /// In en, this message translates to:
  /// **'Name must be 100 characters or fewer.'**
  String get validationNameTooLong;

  /// No description provided for @validationAgeRange.
  ///
  /// In en, this message translates to:
  /// **'Enter an age from 1 to 120.'**
  String get validationAgeRange;

  /// No description provided for @validationHeightRange.
  ///
  /// In en, this message translates to:
  /// **'Enter a height from 50 to 250 cm.'**
  String get validationHeightRange;

  /// No description provided for @validationWeightRange.
  ///
  /// In en, this message translates to:
  /// **'Enter a weight from 2 to 400 kg.'**
  String get validationWeightRange;

  /// No description provided for @validationListLimit.
  ///
  /// In en, this message translates to:
  /// **'Add no more than 20 items.'**
  String get validationListLimit;

  /// No description provided for @validationListItem.
  ///
  /// In en, this message translates to:
  /// **'Each item must contain 1 to 100 characters.'**
  String get validationListItem;

  /// No description provided for @validationListDuplicate.
  ///
  /// In en, this message translates to:
  /// **'This item is already in the list.'**
  String get validationListDuplicate;

  /// No description provided for @validationFailed.
  ///
  /// In en, this message translates to:
  /// **'Please correct the highlighted fields.'**
  String get validationFailed;

  /// No description provided for @reportNameTooLong.
  ///
  /// In en, this message translates to:
  /// **'Report name must be 100 characters or fewer.'**
  String get reportNameTooLong;

  /// No description provided for @reportPdfPageGuidance.
  ///
  /// In en, this message translates to:
  /// **'PDFs are processed up to 20 pages. Longer files may fail after upload.'**
  String get reportPdfPageGuidance;

  /// No description provided for @bodyTemperatureDashboard.
  ///
  /// In en, this message translates to:
  /// **'Wrist temperature'**
  String get bodyTemperatureDashboard;

  /// No description provided for @scoreOutOf100.
  ///
  /// In en, this message translates to:
  /// **'of 100'**
  String get scoreOutOf100;

  /// No description provided for @designSystemDev.
  ///
  /// In en, this message translates to:
  /// **'Design System (dev)'**
  String get designSystemDev;

  /// No description provided for @dashboardHeroTitle.
  ///
  /// In en, this message translates to:
  /// **'Heart health'**
  String get dashboardHeroTitle;

  /// No description provided for @dashboardHeroFactorCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 factor} other{{count} factors}}'**
  String dashboardHeroFactorCount(int count);

  /// No description provided for @dashboardHeroAskLowest.
  ///
  /// In en, this message translates to:
  /// **'{factor} is affecting your score the most. Want to understand why?'**
  String dashboardHeroAskLowest(String factor);

  /// No description provided for @dashboardHeroAskGeneral.
  ///
  /// In en, this message translates to:
  /// **'Want to understand your heart health score?'**
  String get dashboardHeroAskGeneral;

  /// No description provided for @dashboardHeroQuestionLowest.
  ///
  /// In en, this message translates to:
  /// **'Please explain why {factor} is affecting my health score the most.'**
  String dashboardHeroQuestionLowest(String factor);

  /// No description provided for @dashboardHeroQuestionGeneral.
  ///
  /// In en, this message translates to:
  /// **'Please explain my health score and the factors behind it.'**
  String get dashboardHeroQuestionGeneral;

  /// No description provided for @dashboardAttentionTitle.
  ///
  /// In en, this message translates to:
  /// **'From your reports · needs attention'**
  String get dashboardAttentionTitle;

  /// No description provided for @dashboardAttentionAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get dashboardAttentionAll;

  /// No description provided for @dashboardWhatDoesItMean.
  ///
  /// In en, this message translates to:
  /// **'What does it mean?'**
  String get dashboardWhatDoesItMean;

  /// No description provided for @dashboardAllInRange.
  ///
  /// In en, this message translates to:
  /// **'All results in your latest report are within range'**
  String get dashboardAllInRange;

  /// No description provided for @dashboardUploadTitle.
  ///
  /// In en, this message translates to:
  /// **'Upload a report'**
  String get dashboardUploadTitle;

  /// No description provided for @dashboardUploadSubtitle.
  ///
  /// In en, this message translates to:
  /// **'PDF or photo'**
  String get dashboardUploadSubtitle;

  /// No description provided for @dashboardMealTitle.
  ///
  /// In en, this message translates to:
  /// **'Snap your meal'**
  String get dashboardMealTitle;

  /// No description provided for @dashboardMealSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Analyze a meal photo'**
  String get dashboardMealSubtitle;

  /// No description provided for @dashboardMealLastCalories.
  ///
  /// In en, this message translates to:
  /// **'Last meal ≈ {kcal} kcal'**
  String dashboardMealLastCalories(String kcal);

  /// No description provided for @reportDonutResults.
  ///
  /// In en, this message translates to:
  /// **'results'**
  String get reportDonutResults;

  /// No description provided for @reportResultsSummarySemantics.
  ///
  /// In en, this message translates to:
  /// **'{total} results: {normal} normal, {high} high, {low} low'**
  String reportResultsSummarySemantics(
    int total,
    int normal,
    int high,
    int low,
  );

  /// No description provided for @reportTabOutOfRange.
  ///
  /// In en, this message translates to:
  /// **'Out of range · {count}'**
  String reportTabOutOfRange(int count);

  /// No description provided for @reportTabNormal.
  ///
  /// In en, this message translates to:
  /// **'Normal · {count}'**
  String reportTabNormal(int count);

  /// No description provided for @reportTabAll.
  ///
  /// In en, this message translates to:
  /// **'All · {count}'**
  String reportTabAll(int count);

  /// No description provided for @reportWithinRange.
  ///
  /// In en, this message translates to:
  /// **'Within range'**
  String get reportWithinRange;

  /// No description provided for @reportOtherResults.
  ///
  /// In en, this message translates to:
  /// **'Other results'**
  String get reportOtherResults;

  /// No description provided for @reportNoOutOfRangeResults.
  ///
  /// In en, this message translates to:
  /// **'No results are out of range.'**
  String get reportNoOutOfRangeResults;

  /// No description provided for @reportNoNormalResults.
  ///
  /// In en, this message translates to:
  /// **'No results are within range.'**
  String get reportNoNormalResults;

  /// No description provided for @reportAskAboutReport.
  ///
  /// In en, this message translates to:
  /// **'Ask about this report'**
  String get reportAskAboutReport;

  /// No description provided for @reportAskAboutResult.
  ///
  /// In en, this message translates to:
  /// **'Ask about this result'**
  String get reportAskAboutResult;

  /// No description provided for @reportHideExplanation.
  ///
  /// In en, this message translates to:
  /// **'Hide'**
  String get reportHideExplanation;

  /// No description provided for @reportWhatDoesItMean.
  ///
  /// In en, this message translates to:
  /// **'What does it mean?'**
  String get reportWhatDoesItMean;

  /// No description provided for @reportsSubtitle.
  ///
  /// In en, this message translates to:
  /// **'All your lab reports in one place'**
  String get reportsSubtitle;

  /// No description provided for @reportsFilterAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get reportsFilterAll;

  /// No description provided for @reportsNoDate.
  ///
  /// In en, this message translates to:
  /// **'No date'**
  String get reportsNoDate;

  /// No description provided for @trendsExplainer.
  ///
  /// In en, this message translates to:
  /// **'See how your lab results and wearable readings change with each new report and reading.'**
  String get trendsExplainer;

  /// No description provided for @trendsUpdatedAt.
  ///
  /// In en, this message translates to:
  /// **'Updated {time}'**
  String trendsUpdatedAt(String time);

  /// No description provided for @trendsTabLab.
  ///
  /// In en, this message translates to:
  /// **'Lab tests · {count}'**
  String trendsTabLab(int count);

  /// No description provided for @trendsTabWearable.
  ///
  /// In en, this message translates to:
  /// **'Wearable · {count}'**
  String trendsTabWearable(int count);

  /// No description provided for @trendsBiggestChange.
  ///
  /// In en, this message translates to:
  /// **'Biggest change'**
  String get trendsBiggestChange;

  /// No description provided for @trendsAskQuestion.
  ///
  /// In en, this message translates to:
  /// **'What does my {name} trend mean?'**
  String trendsAskQuestion(String name);

  /// No description provided for @trendsFromWearable.
  ///
  /// In en, this message translates to:
  /// **'From your wearable'**
  String get trendsFromWearable;

  /// No description provided for @trendsLast7Days.
  ///
  /// In en, this message translates to:
  /// **'Last 7 days'**
  String get trendsLast7Days;

  /// No description provided for @trendsFromLab.
  ///
  /// In en, this message translates to:
  /// **'From your lab tests'**
  String get trendsFromLab;

  /// No description provided for @trendsMarkerCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 marker} other{{count} markers}}'**
  String trendsMarkerCount(int count);

  /// No description provided for @trendsShowMore.
  ///
  /// In en, this message translates to:
  /// **'Show {count} more'**
  String trendsShowMore(int count);

  /// No description provided for @trendsNotEnoughNote.
  ///
  /// In en, this message translates to:
  /// **'“Not enough readings” means there are still too few readings, or their dates aren\'t clear. Each new report you upload makes the direction clearer.'**
  String get trendsNotEnoughNote;

  /// No description provided for @trendReadingCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 reading} other{{count} readings}}'**
  String trendReadingCount(int count);

  /// No description provided for @trendTwoReadingsNote.
  ///
  /// In en, this message translates to:
  /// **'2 readings · one more needed'**
  String get trendTwoReadingsNote;

  /// No description provided for @trendRising.
  ///
  /// In en, this message translates to:
  /// **'Rising'**
  String get trendRising;

  /// No description provided for @trendFalling.
  ///
  /// In en, this message translates to:
  /// **'Falling'**
  String get trendFalling;

  /// No description provided for @trendUpAndDown.
  ///
  /// In en, this message translates to:
  /// **'Up and down'**
  String get trendUpAndDown;

  /// No description provided for @trendUpAndDownShort.
  ///
  /// In en, this message translates to:
  /// **'Up and down'**
  String get trendUpAndDownShort;

  /// No description provided for @trendNotEnoughReadings.
  ///
  /// In en, this message translates to:
  /// **'Not enough readings'**
  String get trendNotEnoughReadings;

  /// No description provided for @trendChangeFromTo.
  ///
  /// In en, this message translates to:
  /// **'From {first} to {last} over {period}'**
  String trendChangeFromTo(String first, String last, String period);

  /// No description provided for @trendChangeSameDay.
  ///
  /// In en, this message translates to:
  /// **'From {first} to {last} on the same day'**
  String trendChangeSameDay(String first, String last);

  /// No description provided for @trendOneReading.
  ///
  /// In en, this message translates to:
  /// **'One reading so far: {value}'**
  String trendOneReading(String value);

  /// No description provided for @trendPeriodDays.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 day} other{{count} days}}'**
  String trendPeriodDays(int count);

  /// No description provided for @trendPeriodWeeks.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 week} other{{count} weeks}}'**
  String trendPeriodWeeks(int count);

  /// No description provided for @trendPeriodMonths.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 month} other{{count} months}}'**
  String trendPeriodMonths(int count);

  /// No description provided for @trendPeriodYears.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 year} other{{count} years}}'**
  String trendPeriodYears(int count);

  /// No description provided for @trendLegendNoFlag.
  ///
  /// In en, this message translates to:
  /// **'No flag'**
  String get trendLegendNoFlag;

  /// No description provided for @trendSourceReport.
  ///
  /// In en, this message translates to:
  /// **'From a lab report'**
  String get trendSourceReport;

  /// No description provided for @heartScoreHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'Score over time'**
  String get heartScoreHistoryTitle;

  /// No description provided for @heartScoreContributes.
  ///
  /// In en, this message translates to:
  /// **'This factor contributes {points} out of 100'**
  String heartScoreContributes(String points);

  /// No description provided for @heartScoreUnavailableNeed.
  ///
  /// In en, this message translates to:
  /// **'Unavailable — we need {what} to calculate it'**
  String heartScoreUnavailableNeed(String what);

  /// No description provided for @heartScoreNeedProfile.
  ///
  /// In en, this message translates to:
  /// **'your height and weight in your profile'**
  String get heartScoreNeedProfile;

  /// No description provided for @heartScoreNeedLipidsTest.
  ///
  /// In en, this message translates to:
  /// **'a blood lipids test'**
  String get heartScoreNeedLipidsTest;

  /// No description provided for @heartScoreNeedGlucoseTest.
  ///
  /// In en, this message translates to:
  /// **'a blood glucose test'**
  String get heartScoreNeedGlucoseTest;

  /// No description provided for @heartScoreFromReport.
  ///
  /// In en, this message translates to:
  /// **'From a report · {date}'**
  String heartScoreFromReport(String date);

  /// No description provided for @heartScoreFromReportNoDate.
  ///
  /// In en, this message translates to:
  /// **'From a report'**
  String get heartScoreFromReportNoDate;

  /// No description provided for @heartScoreFromProfile.
  ///
  /// In en, this message translates to:
  /// **'From your profile'**
  String get heartScoreFromProfile;

  /// No description provided for @heartScoreAttentionResults.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 result needs attention} other{{count} results need attention}}'**
  String heartScoreAttentionResults(int count);

  /// No description provided for @heartScoreCantCalculate.
  ///
  /// In en, this message translates to:
  /// **'Your score can\'t be calculated yet'**
  String get heartScoreCantCalculate;

  /// No description provided for @heartScoreMissing.
  ///
  /// In en, this message translates to:
  /// **'Missing: {missing}'**
  String heartScoreMissing(String missing);

  /// No description provided for @heartScoreListSeparator.
  ///
  /// In en, this message translates to:
  /// **', '**
  String get heartScoreListSeparator;

  /// No description provided for @heartScoreUploadAction.
  ///
  /// In en, this message translates to:
  /// **'Upload a report'**
  String get heartScoreUploadAction;

  /// No description provided for @heartScoreCompleteProfileAction.
  ///
  /// In en, this message translates to:
  /// **'Complete profile'**
  String get heartScoreCompleteProfileAction;

  /// No description provided for @alertsUnreadCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 unread alert} other{{count} unread alerts}}'**
  String alertsUnreadCount(int count);

  /// No description provided for @alertsEmptyMessage.
  ///
  /// In en, this message translates to:
  /// **'We\'ll let you know when something needs your attention.'**
  String get alertsEmptyMessage;

  /// No description provided for @alertSeverityHigh.
  ///
  /// In en, this message translates to:
  /// **'Important'**
  String get alertSeverityHigh;

  /// No description provided for @alertSeverityLow.
  ///
  /// In en, this message translates to:
  /// **'Info'**
  String get alertSeverityLow;

  /// No description provided for @alertAbnormalTitle.
  ///
  /// In en, this message translates to:
  /// **'Results need your attention'**
  String get alertAbnormalTitle;

  /// No description provided for @alertAbnormalMessage.
  ///
  /// In en, this message translates to:
  /// **'Some results in your report are outside the reference range.'**
  String get alertAbnormalMessage;

  /// No description provided for @alertReportFailedTitle.
  ///
  /// In en, this message translates to:
  /// **'Report couldn\'t be processed'**
  String get alertReportFailedTitle;

  /// No description provided for @alertReportFailedMessage.
  ///
  /// In en, this message translates to:
  /// **'Try uploading the report again with a clearer file.'**
  String get alertReportFailedMessage;

  /// No description provided for @alertUnsupportedTitle.
  ///
  /// In en, this message translates to:
  /// **'Unsupported report type'**
  String get alertUnsupportedTitle;

  /// No description provided for @alertUnsupportedMessage.
  ///
  /// In en, this message translates to:
  /// **'We couldn\'t find supported tests in this report.'**
  String get alertUnsupportedMessage;

  /// No description provided for @alertProfileTitle.
  ///
  /// In en, this message translates to:
  /// **'Complete your health profile'**
  String get alertProfileTitle;

  /// No description provided for @alertProfileMessage.
  ///
  /// In en, this message translates to:
  /// **'Some details help us calculate your score accurately.'**
  String get alertProfileMessage;

  /// No description provided for @alertBatteryTitle.
  ///
  /// In en, this message translates to:
  /// **'Device battery is low'**
  String get alertBatteryTitle;

  /// No description provided for @alertBatteryMessage.
  ///
  /// In en, this message translates to:
  /// **'Charge your device to keep readings coming.'**
  String get alertBatteryMessage;

  /// No description provided for @alertNoReadingsTitle.
  ///
  /// In en, this message translates to:
  /// **'No new readings'**
  String get alertNoReadingsTitle;

  /// No description provided for @alertNoReadingsMessage.
  ///
  /// In en, this message translates to:
  /// **'Check that your device is connected.'**
  String get alertNoReadingsMessage;

  /// No description provided for @alertMealTitle.
  ///
  /// In en, this message translates to:
  /// **'A note about your meal'**
  String get alertMealTitle;

  /// No description provided for @alertMealMessage.
  ///
  /// In en, this message translates to:
  /// **'Your meal relates to results in your reports.'**
  String get alertMealMessage;

  /// No description provided for @alertGenericTitle.
  ///
  /// In en, this message translates to:
  /// **'New alert'**
  String get alertGenericTitle;

  /// No description provided for @alertActionViewMeal.
  ///
  /// In en, this message translates to:
  /// **'View meal'**
  String get alertActionViewMeal;

  /// No description provided for @mealFromGallery.
  ///
  /// In en, this message translates to:
  /// **'From gallery'**
  String get mealFromGallery;

  /// No description provided for @mealAnalyzingHint.
  ///
  /// In en, this message translates to:
  /// **'This may take a few seconds.'**
  String get mealAnalyzingHint;

  /// No description provided for @mealUnnamed.
  ///
  /// In en, this message translates to:
  /// **'Meal'**
  String get mealUnnamed;

  /// No description provided for @mealDetailsTitle.
  ///
  /// In en, this message translates to:
  /// **'Meal details'**
  String get mealDetailsTitle;

  /// No description provided for @mealKcal.
  ///
  /// In en, this message translates to:
  /// **'kcal'**
  String get mealKcal;

  /// No description provided for @mealCaloriesUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t estimate calories'**
  String get mealCaloriesUnavailable;

  /// No description provided for @mealFoodCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =0{No foods} =1{1 food} other{{count} foods}}'**
  String mealFoodCount(int count);

  /// No description provided for @mealLinkedToReports.
  ///
  /// In en, this message translates to:
  /// **'Linked to your reports'**
  String get mealLinkedToReports;

  /// No description provided for @mealNotRecognized.
  ///
  /// In en, this message translates to:
  /// **'Not recognized'**
  String get mealNotRecognized;

  /// No description provided for @mealLinkedNotesTitle.
  ///
  /// In en, this message translates to:
  /// **'Linked to your report results'**
  String get mealLinkedNotesTitle;

  /// No description provided for @mealLinkedExplain.
  ///
  /// In en, this message translates to:
  /// **'That\'s why this meal is marked “Linked to your reports”.'**
  String get mealLinkedExplain;

  /// No description provided for @mealNoteFallback.
  ///
  /// In en, this message translates to:
  /// **'This meal relates to your {biomarker} result.'**
  String mealNoteFallback(String biomarker);

  /// No description provided for @mealNoteSourceLine.
  ///
  /// In en, this message translates to:
  /// **'Source: {source}'**
  String mealNoteSourceLine(String source);

  /// No description provided for @mealAskAbout.
  ///
  /// In en, this message translates to:
  /// **'Ask about this meal'**
  String get mealAskAbout;

  /// No description provided for @mealAskQuestion.
  ///
  /// In en, this message translates to:
  /// **'What do you think of this meal?'**
  String get mealAskQuestion;

  /// No description provided for @mealTryAgain.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get mealTryAgain;

  /// No description provided for @deviceDataStress.
  ///
  /// In en, this message translates to:
  /// **'Stress Estimate'**
  String get deviceDataStress;

  /// No description provided for @bandPhaseDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Disconnected'**
  String get bandPhaseDisconnected;

  /// No description provided for @bandPhaseScanning.
  ///
  /// In en, this message translates to:
  /// **'Searching for RepoCare Band…'**
  String get bandPhaseScanning;

  /// No description provided for @bandPhaseConnecting.
  ///
  /// In en, this message translates to:
  /// **'Connecting…'**
  String get bandPhaseConnecting;

  /// No description provided for @bandPhaseConnected.
  ///
  /// In en, this message translates to:
  /// **'Connected'**
  String get bandPhaseConnected;

  /// No description provided for @bandPhaseReconnecting.
  ///
  /// In en, this message translates to:
  /// **'Reconnecting… ({attempt} of {total})'**
  String bandPhaseReconnecting(int attempt, int total);

  /// No description provided for @bandPhaseSleeping.
  ///
  /// In en, this message translates to:
  /// **'Sleeping'**
  String get bandPhaseSleeping;

  /// No description provided for @bandPhaseWaking.
  ///
  /// In en, this message translates to:
  /// **'Waking…'**
  String get bandPhaseWaking;

  /// No description provided for @bandPhaseSleepPending.
  ///
  /// In en, this message translates to:
  /// **'Going to sleep…'**
  String get bandPhaseSleepPending;

  /// No description provided for @bandPhaseNoData.
  ///
  /// In en, this message translates to:
  /// **'Connected – no data'**
  String get bandPhaseNoData;

  /// No description provided for @bandActionSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep Band'**
  String get bandActionSleep;

  /// No description provided for @bandActionWake.
  ///
  /// In en, this message translates to:
  /// **'Wake Band'**
  String get bandActionWake;

  /// No description provided for @bandActionDisconnect.
  ///
  /// In en, this message translates to:
  /// **'Disconnect'**
  String get bandActionDisconnect;

  /// No description provided for @bandActionCancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get bandActionCancel;

  /// No description provided for @bandBatteryUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Battery unavailable'**
  String get bandBatteryUnavailable;

  /// No description provided for @bandBatteryCharging.
  ///
  /// In en, this message translates to:
  /// **'Charging'**
  String get bandBatteryCharging;

  /// No description provided for @bandLiveReadings.
  ///
  /// In en, this message translates to:
  /// **'Live readings'**
  String get bandLiveReadings;

  /// No description provided for @bandMetricHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Heart Rate'**
  String get bandMetricHeartRate;

  /// No description provided for @bandMetricSpo2.
  ///
  /// In en, this message translates to:
  /// **'SpO₂ Estimate'**
  String get bandMetricSpo2;

  /// No description provided for @bandMetricSkinTemp.
  ///
  /// In en, this message translates to:
  /// **'Wrist Skin Temperature'**
  String get bandMetricSkinTemp;

  /// No description provided for @bandMetricStress.
  ///
  /// In en, this message translates to:
  /// **'Stress Estimate'**
  String get bandMetricStress;

  /// No description provided for @bandUnitBpm.
  ///
  /// In en, this message translates to:
  /// **'BPM'**
  String get bandUnitBpm;

  /// No description provided for @bandConfidenceHigh.
  ///
  /// In en, this message translates to:
  /// **'High confidence'**
  String get bandConfidenceHigh;

  /// No description provided for @bandConfidenceMedium.
  ///
  /// In en, this message translates to:
  /// **'Medium confidence'**
  String get bandConfidenceMedium;

  /// No description provided for @bandConfidenceLow.
  ///
  /// In en, this message translates to:
  /// **'Low confidence'**
  String get bandConfidenceLow;

  /// No description provided for @bandSpo2Note.
  ///
  /// In en, this message translates to:
  /// **'Uncalibrated prototype estimate'**
  String get bandSpo2Note;

  /// No description provided for @bandTempStabilizing.
  ///
  /// In en, this message translates to:
  /// **'Stabilizing'**
  String get bandTempStabilizing;

  /// No description provided for @bandTempReady.
  ///
  /// In en, this message translates to:
  /// **'Ready'**
  String get bandTempReady;

  /// No description provided for @bandTempDeviceHeat.
  ///
  /// In en, this message translates to:
  /// **'Device warming'**
  String get bandTempDeviceHeat;

  /// No description provided for @bandTempNote.
  ///
  /// In en, this message translates to:
  /// **'Skin surface temperature, not core body temperature.'**
  String get bandTempNote;

  /// No description provided for @bandValueUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Unavailable'**
  String get bandValueUnavailable;

  /// No description provided for @bandReasonNoContact.
  ///
  /// In en, this message translates to:
  /// **'Rest a fingertip lightly on the sensor'**
  String get bandReasonNoContact;

  /// No description provided for @bandReasonSettling.
  ///
  /// In en, this message translates to:
  /// **'Settling…'**
  String get bandReasonSettling;

  /// No description provided for @bandReasonMeasuring.
  ///
  /// In en, this message translates to:
  /// **'Measuring…'**
  String get bandReasonMeasuring;

  /// No description provided for @bandReasonSensorMissing.
  ///
  /// In en, this message translates to:
  /// **'Pulse sensor not detected'**
  String get bandReasonSensorMissing;

  /// No description provided for @bandReasonMotion.
  ///
  /// In en, this message translates to:
  /// **'Keep still'**
  String get bandReasonMotion;

  /// No description provided for @bandStressLow.
  ///
  /// In en, this message translates to:
  /// **'Low'**
  String get bandStressLow;

  /// No description provided for @bandStressModerate.
  ///
  /// In en, this message translates to:
  /// **'Moderate'**
  String get bandStressModerate;

  /// No description provided for @bandStressHigh.
  ///
  /// In en, this message translates to:
  /// **'High'**
  String get bandStressHigh;

  /// No description provided for @bandStressScore.
  ///
  /// In en, this message translates to:
  /// **'{score} / 100'**
  String bandStressScore(int score);

  /// No description provided for @bandStressBaselineNote.
  ///
  /// In en, this message translates to:
  /// **'Compared with your personal baseline'**
  String get bandStressBaselineNote;

  /// No description provided for @bandStressDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'Experimental physiological estimate, not a diagnosis.'**
  String get bandStressDisclaimer;

  /// No description provided for @bandStressLastResult.
  ///
  /// In en, this message translates to:
  /// **'Last result: {level} ({score})'**
  String bandStressLastResult(String level, String score);

  /// No description provided for @bandStressMsgSensorMissing.
  ///
  /// In en, this message translates to:
  /// **'Pulse sensor not detected'**
  String get bandStressMsgSensorMissing;

  /// No description provided for @bandStressMsgMovement.
  ///
  /// In en, this message translates to:
  /// **'Movement detected – keep still'**
  String get bandStressMsgMovement;

  /// No description provided for @bandStressMsgNotCalibrated.
  ///
  /// In en, this message translates to:
  /// **'Not calibrated yet – rest a fingertip on the sensor and sit still for 2 minutes'**
  String get bandStressMsgNotCalibrated;

  /// No description provided for @bandStressMsgPlaceFinger.
  ///
  /// In en, this message translates to:
  /// **'Rest a fingertip on the sensor and keep still for a 60 s check'**
  String get bandStressMsgPlaceFinger;

  /// No description provided for @bandStressMsgCalibrating.
  ///
  /// In en, this message translates to:
  /// **'Calibrating – sit still, {seconds} s left'**
  String bandStressMsgCalibrating(int seconds);

  /// No description provided for @bandStressMsgWaitingHr.
  ///
  /// In en, this message translates to:
  /// **'Calibrating – waiting for valid heart rate'**
  String get bandStressMsgWaitingHr;

  /// No description provided for @bandStressMsgWaitingWindow.
  ///
  /// In en, this message translates to:
  /// **'Calibrating – waiting for a clean 2-minute window'**
  String get bandStressMsgWaitingWindow;

  /// No description provided for @bandStressMsgCalibrationSaved.
  ///
  /// In en, this message translates to:
  /// **'Baseline saved – keep still {seconds} s more'**
  String bandStressMsgCalibrationSaved(int seconds);

  /// No description provided for @bandStressMsgMeasuring.
  ///
  /// In en, this message translates to:
  /// **'Measuring – keep still, {seconds} s left'**
  String bandStressMsgMeasuring(int seconds);

  /// No description provided for @bandStressMsgWaitingBeats.
  ///
  /// In en, this message translates to:
  /// **'Waiting for clean beats'**
  String get bandStressMsgWaitingBeats;

  /// No description provided for @bandStressMsgStable.
  ///
  /// In en, this message translates to:
  /// **'Stable result'**
  String get bandStressMsgStable;

  /// No description provided for @bandStressMsgPreliminary.
  ///
  /// In en, this message translates to:
  /// **'Preliminary – keep still for a stable result'**
  String get bandStressMsgPreliminary;

  /// No description provided for @bandStressMsgSleeping.
  ///
  /// In en, this message translates to:
  /// **'Band is sleeping'**
  String get bandStressMsgSleeping;

  /// No description provided for @bandStressMsgDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Band not connected'**
  String get bandStressMsgDisconnected;

  /// No description provided for @bandSignalGood.
  ///
  /// In en, this message translates to:
  /// **'Good signal'**
  String get bandSignalGood;

  /// No description provided for @bandSignalFair.
  ///
  /// In en, this message translates to:
  /// **'Fair signal'**
  String get bandSignalFair;

  /// No description provided for @bandSignalWeak.
  ///
  /// In en, this message translates to:
  /// **'Weak signal'**
  String get bandSignalWeak;

  /// No description provided for @bandSignalNone.
  ///
  /// In en, this message translates to:
  /// **'No signal'**
  String get bandSignalNone;

  /// No description provided for @bandStill.
  ///
  /// In en, this message translates to:
  /// **'Still'**
  String get bandStill;

  /// No description provided for @bandMoving.
  ///
  /// In en, this message translates to:
  /// **'Moving'**
  String get bandMoving;

  /// No description provided for @bandUpdatedNow.
  ///
  /// In en, this message translates to:
  /// **'Updated now'**
  String get bandUpdatedNow;

  /// No description provided for @bandUpdatedAgo.
  ///
  /// In en, this message translates to:
  /// **'Updated {seconds} s ago'**
  String bandUpdatedAgo(int seconds);

  /// No description provided for @bandFingertipHint.
  ///
  /// In en, this message translates to:
  /// **'Use light, steady fingertip contact. Do not press the sensor hard.'**
  String get bandFingertipHint;

  /// No description provided for @bandSleepingHint.
  ///
  /// In en, this message translates to:
  /// **'The band is in standby. Measurements are paused and Bluetooth stays connected.'**
  String get bandSleepingHint;

  /// No description provided for @bandWakingHint.
  ///
  /// In en, this message translates to:
  /// **'Restarting sensors. Readings settle again before they appear.'**
  String get bandWakingHint;

  /// No description provided for @bandSessionProgress.
  ///
  /// In en, this message translates to:
  /// **'Measurement session {seconds} s'**
  String bandSessionProgress(int seconds);

  /// No description provided for @bandSavedReadings.
  ///
  /// In en, this message translates to:
  /// **'{count} readings saved to RepoCare'**
  String bandSavedReadings(int count);

  /// No description provided for @bandSavingFailed.
  ///
  /// In en, this message translates to:
  /// **'Some readings could not be saved. They are not retried.'**
  String get bandSavingFailed;

  /// No description provided for @bandRegistering.
  ///
  /// In en, this message translates to:
  /// **'Linking the band to your account…'**
  String get bandRegistering;

  /// No description provided for @bandRegistrationFailed.
  ///
  /// In en, this message translates to:
  /// **'Could not link the band to your account. Readings are not saved yet.'**
  String get bandRegistrationFailed;

  /// No description provided for @bandDemoNotice.
  ///
  /// In en, this message translates to:
  /// **'Demo band (emulator). Values are simulated and never saved.'**
  String get bandDemoNotice;

  /// No description provided for @bandDemoSimulateLoss.
  ///
  /// In en, this message translates to:
  /// **'Simulate signal loss'**
  String get bandDemoSimulateLoss;

  /// No description provided for @bandDemoSimulatedTag.
  ///
  /// In en, this message translates to:
  /// **'Simulated'**
  String get bandDemoSimulatedTag;

  /// No description provided for @bandIssueBluetoothUnsupported.
  ///
  /// In en, this message translates to:
  /// **'Bluetooth is not available on this device.'**
  String get bandIssueBluetoothUnsupported;

  /// No description provided for @bandIssueBluetoothOff.
  ///
  /// In en, this message translates to:
  /// **'Bluetooth is off. Turn it on and try again.'**
  String get bandIssueBluetoothOff;

  /// No description provided for @bandIssuePermissionDenied.
  ///
  /// In en, this message translates to:
  /// **'Bluetooth permission was denied. Allow “Nearby devices” for RepoCare in Settings, then try again.'**
  String get bandIssuePermissionDenied;

  /// No description provided for @bandIssueLocationOff.
  ///
  /// In en, this message translates to:
  /// **'Turn on Location services to scan for the band (required on this Android version).'**
  String get bandIssueLocationOff;

  /// No description provided for @bandIssueDeviceNotFound.
  ///
  /// In en, this message translates to:
  /// **'RepoCare Band was not found. Make sure it is charged and nearby.'**
  String get bandIssueDeviceNotFound;

  /// No description provided for @bandIssueConnectionFailed.
  ///
  /// In en, this message translates to:
  /// **'Could not connect to the band. Try again.'**
  String get bandIssueConnectionFailed;

  /// No description provided for @bandIssueConnectionLost.
  ///
  /// In en, this message translates to:
  /// **'Connection to the band was lost.'**
  String get bandIssueConnectionLost;

  /// No description provided for @bandIssueProtocolUnsupported.
  ///
  /// In en, this message translates to:
  /// **'This band sends an unsupported data format. Update the band firmware or the app.'**
  String get bandIssueProtocolUnsupported;

  /// No description provided for @bandIssueMissingCharacteristics.
  ///
  /// In en, this message translates to:
  /// **'This device does not provide the RepoCare Band service.'**
  String get bandIssueMissingCharacteristics;

  /// No description provided for @bandIssueCommandFailed.
  ///
  /// In en, this message translates to:
  /// **'The command could not be sent. Try again.'**
  String get bandIssueCommandFailed;

  /// No description provided for @bandIssueCommandNotConfirmed.
  ///
  /// In en, this message translates to:
  /// **'The band did not confirm the command. Check the connection and try again.'**
  String get bandIssueCommandNotConfirmed;

  /// No description provided for @bandIssueCommandRejected.
  ///
  /// In en, this message translates to:
  /// **'The band did not accept the command.'**
  String get bandIssueCommandRejected;

  /// No description provided for @bandIssueWakeNoData.
  ///
  /// In en, this message translates to:
  /// **'The band woke up but has not sent measurements yet.'**
  String get bandIssueWakeNoData;

  /// No description provided for @bandTechnicalDetails.
  ///
  /// In en, this message translates to:
  /// **'Technical details'**
  String get bandTechnicalDetails;

  /// No description provided for @bandTechPpgState.
  ///
  /// In en, this message translates to:
  /// **'PPG state'**
  String get bandTechPpgState;

  /// No description provided for @bandTechSignalQuality.
  ///
  /// In en, this message translates to:
  /// **'Signal quality'**
  String get bandTechSignalQuality;

  /// No description provided for @bandTechHrConfidence.
  ///
  /// In en, this message translates to:
  /// **'HR confidence'**
  String get bandTechHrConfidence;

  /// No description provided for @bandTechRhythm.
  ///
  /// In en, this message translates to:
  /// **'Rhythm check (autocorrelation)'**
  String get bandTechRhythm;

  /// No description provided for @bandTechPrv.
  ///
  /// In en, this message translates to:
  /// **'PRV (RMSSD)'**
  String get bandTechPrv;

  /// No description provided for @bandTechPrvWindow.
  ///
  /// In en, this message translates to:
  /// **'PRV window'**
  String get bandTechPrvWindow;

  /// No description provided for @bandTechCoverage.
  ///
  /// In en, this message translates to:
  /// **'Beat coverage'**
  String get bandTechCoverage;

  /// No description provided for @bandTechRejected.
  ///
  /// In en, this message translates to:
  /// **'Rejected beats'**
  String get bandTechRejected;

  /// No description provided for @bandTechSession.
  ///
  /// In en, this message translates to:
  /// **'Session time'**
  String get bandTechSession;

  /// No description provided for @bandTechSpo2Ratio.
  ///
  /// In en, this message translates to:
  /// **'SpO₂ ratio (R)'**
  String get bandTechSpo2Ratio;

  /// No description provided for @bandTechPerfusion.
  ///
  /// In en, this message translates to:
  /// **'Perfusion index'**
  String get bandTechPerfusion;

  /// No description provided for @bandTechMotion.
  ///
  /// In en, this message translates to:
  /// **'Motion RMS'**
  String get bandTechMotion;

  /// No description provided for @bandTechTempState.
  ///
  /// In en, this message translates to:
  /// **'Temperature state'**
  String get bandTechTempState;

  /// No description provided for @bandTechBatteryVoltage.
  ///
  /// In en, this message translates to:
  /// **'Battery voltage'**
  String get bandTechBatteryVoltage;

  /// No description provided for @bandTechUptime.
  ///
  /// In en, this message translates to:
  /// **'Uptime'**
  String get bandTechUptime;

  /// No description provided for @bandTechBootId.
  ///
  /// In en, this message translates to:
  /// **'Boot ID'**
  String get bandTechBootId;

  /// No description provided for @bandTechSequence.
  ///
  /// In en, this message translates to:
  /// **'Packet sequence'**
  String get bandTechSequence;

  /// No description provided for @bandTechMissed.
  ///
  /// In en, this message translates to:
  /// **'Missed packets'**
  String get bandTechMissed;

  /// No description provided for @bandTechPacketVersion.
  ///
  /// In en, this message translates to:
  /// **'Packet version'**
  String get bandTechPacketVersion;

  /// No description provided for @bandTechBaseline.
  ///
  /// In en, this message translates to:
  /// **'Stress baseline'**
  String get bandTechBaseline;

  /// No description provided for @bandTechBaselineNone.
  ///
  /// In en, this message translates to:
  /// **'Not calibrated'**
  String get bandTechBaselineNone;

  /// No description provided for @bandTechBaselineNotSaved.
  ///
  /// In en, this message translates to:
  /// **'Kept for this connection only (could not be saved)'**
  String get bandTechBaselineNotSaved;

  /// No description provided for @bandRecalibrate.
  ///
  /// In en, this message translates to:
  /// **'Recalibrate stress baseline'**
  String get bandRecalibrate;

  /// No description provided for @glucoseTrendRisingFast.
  ///
  /// In en, this message translates to:
  /// **'Rising quickly'**
  String get glucoseTrendRisingFast;

  /// No description provided for @glucoseTrendRising.
  ///
  /// In en, this message translates to:
  /// **'Rising'**
  String get glucoseTrendRising;

  /// No description provided for @glucoseTrendRisingSlowly.
  ///
  /// In en, this message translates to:
  /// **'Rising slowly'**
  String get glucoseTrendRisingSlowly;

  /// No description provided for @glucoseTrendSteady.
  ///
  /// In en, this message translates to:
  /// **'Steady'**
  String get glucoseTrendSteady;

  /// No description provided for @glucoseTrendFallingSlowly.
  ///
  /// In en, this message translates to:
  /// **'Falling slowly'**
  String get glucoseTrendFallingSlowly;

  /// No description provided for @glucoseTrendFalling.
  ///
  /// In en, this message translates to:
  /// **'Falling'**
  String get glucoseTrendFalling;

  /// No description provided for @glucoseTrendFallingFast.
  ///
  /// In en, this message translates to:
  /// **'Falling quickly'**
  String get glucoseTrendFallingFast;

  /// No description provided for @glucoseChartSemantics.
  ///
  /// In en, this message translates to:
  /// **'Glucose chart with {count} readings from {from} to {to}.'**
  String glucoseChartSemantics(int count, String from, String to);

  /// No description provided for @glucoseChartPointSemantics.
  ///
  /// In en, this message translates to:
  /// **'{value} at {time}'**
  String glucoseChartPointSemantics(String value, String time);

  /// No description provided for @glucoseValueMgDl.
  ///
  /// In en, this message translates to:
  /// **'{value} mg/dL'**
  String glucoseValueMgDl(String value);

  /// No description provided for @glucoseInsightsTitle.
  ///
  /// In en, this message translates to:
  /// **'Glucose'**
  String get glucoseInsightsTitle;

  /// No description provided for @glucoseInsightsSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Nightscout'**
  String get glucoseInsightsSubtitle;

  /// No description provided for @glucoseInsightsDescription.
  ///
  /// In en, this message translates to:
  /// **'View glucose readings from your Nightscout site.'**
  String get glucoseInsightsDescription;

  /// No description provided for @glucoseInsightsDataNote.
  ///
  /// In en, this message translates to:
  /// **'RepoCare only reads glucose readings from your Nightscout site. It never changes anything there.'**
  String get glucoseInsightsDataNote;

  /// No description provided for @glucoseInsightsSafetyNotice.
  ///
  /// In en, this message translates to:
  /// **'Glucose readings are for information only. Do not use them to decide insulin doses or treatment.'**
  String get glucoseInsightsSafetyNotice;

  /// No description provided for @glucoseInsightsNotAvailable.
  ///
  /// In en, this message translates to:
  /// **'Glucose is not available yet.'**
  String get glucoseInsightsNotAvailable;

  /// No description provided for @nightscoutConnectTitle.
  ///
  /// In en, this message translates to:
  /// **'Connect your Nightscout site'**
  String get nightscoutConnectTitle;

  /// No description provided for @nightscoutSiteUrlLabel.
  ///
  /// In en, this message translates to:
  /// **'Nightscout URL'**
  String get nightscoutSiteUrlLabel;

  /// No description provided for @nightscoutAccessKeyLabel.
  ///
  /// In en, this message translates to:
  /// **'Access Key'**
  String get nightscoutAccessKeyLabel;

  /// No description provided for @nightscoutShowAccessKey.
  ///
  /// In en, this message translates to:
  /// **'Show access key'**
  String get nightscoutShowAccessKey;

  /// No description provided for @nightscoutHideAccessKey.
  ///
  /// In en, this message translates to:
  /// **'Hide access key'**
  String get nightscoutHideAccessKey;

  /// No description provided for @nightscoutAccessKeyNote.
  ///
  /// In en, this message translates to:
  /// **'Use a read-only access key (role \"readable\").'**
  String get nightscoutAccessKeyNote;

  /// No description provided for @nightscoutConnect.
  ///
  /// In en, this message translates to:
  /// **'Connect'**
  String get nightscoutConnect;

  /// No description provided for @nightscoutReconnect.
  ///
  /// In en, this message translates to:
  /// **'Reconnect'**
  String get nightscoutReconnect;

  /// No description provided for @nightscoutSetupGuideLink.
  ///
  /// In en, this message translates to:
  /// **'How to set up Nightscout?'**
  String get nightscoutSetupGuideLink;

  /// No description provided for @nightscoutSiteUrlRequired.
  ///
  /// In en, this message translates to:
  /// **'Enter your Nightscout URL.'**
  String get nightscoutSiteUrlRequired;

  /// No description provided for @nightscoutAccessKeyRequired.
  ///
  /// In en, this message translates to:
  /// **'Enter your access key.'**
  String get nightscoutAccessKeyRequired;

  /// No description provided for @nightscoutErrorInvalidSiteUrl.
  ///
  /// In en, this message translates to:
  /// **'Enter only the HTTPS address of your Nightscout site, without a path, port or extra parts.'**
  String get nightscoutErrorInvalidSiteUrl;

  /// No description provided for @nightscoutErrorSiteNotAllowed.
  ///
  /// In en, this message translates to:
  /// **'Only Nightscout Pro sites (HTTPS) are supported for now.'**
  String get nightscoutErrorSiteNotAllowed;

  /// No description provided for @nightscoutErrorInvalidAccessKey.
  ///
  /// In en, this message translates to:
  /// **'This doesn\'t look like a Nightscout access key. Copy the token from Admin Tools, not the API secret.'**
  String get nightscoutErrorInvalidAccessKey;

  /// No description provided for @nightscoutErrorAccessKeyRejected.
  ///
  /// In en, this message translates to:
  /// **'Nightscout didn\'t accept this access key. It may be wrong, revoked or expired.'**
  String get nightscoutErrorAccessKeyRejected;

  /// No description provided for @nightscoutErrorAccessKeyNotReadOnly.
  ///
  /// In en, this message translates to:
  /// **'This key can change data. Create a key with only the \"readable\" role.'**
  String get nightscoutErrorAccessKeyNotReadOnly;

  /// No description provided for @nightscoutErrorPermissionMissing.
  ///
  /// In en, this message translates to:
  /// **'This key can\'t read glucose entries or treatments. Check its role in Admin Tools.'**
  String get nightscoutErrorPermissionMissing;

  /// No description provided for @nightscoutErrorUnsupportedServer.
  ///
  /// In en, this message translates to:
  /// **'This site doesn\'t offer the Nightscout API version RepoCare needs (API v3).'**
  String get nightscoutErrorUnsupportedServer;

  /// No description provided for @nightscoutErrorRateLimited.
  ///
  /// In en, this message translates to:
  /// **'Nightscout asked RepoCare to slow down. Please try again in a few minutes.'**
  String get nightscoutErrorRateLimited;

  /// No description provided for @nightscoutErrorUpstreamUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reach your Nightscout site. Please try again later.'**
  String get nightscoutErrorUpstreamUnavailable;

  /// No description provided for @nightscoutErrorTemporarilyUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Glucose is temporarily unavailable. Please try again later.'**
  String get nightscoutErrorTemporarilyUnavailable;

  /// No description provided for @nightscoutErrorValidation.
  ///
  /// In en, this message translates to:
  /// **'Check the site URL and access key, then try again.'**
  String get nightscoutErrorValidation;

  /// No description provided for @nightscoutErrorNetwork.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reach RepoCare. Check your connection and try again.'**
  String get nightscoutErrorNetwork;

  /// No description provided for @nightscoutErrorSessionExpired.
  ///
  /// In en, this message translates to:
  /// **'Your session expired. Please sign in again.'**
  String get nightscoutErrorSessionExpired;

  /// No description provided for @nightscoutErrorNotConnected.
  ///
  /// In en, this message translates to:
  /// **'Nightscout is not connected.'**
  String get nightscoutErrorNotConnected;

  /// No description provided for @nightscoutErrorAuthFailed.
  ///
  /// In en, this message translates to:
  /// **'Nightscout no longer accepts your access key. Reconnect with a new key.'**
  String get nightscoutErrorAuthFailed;

  /// No description provided for @nightscoutErrorSyncInProgress.
  ///
  /// In en, this message translates to:
  /// **'A sync is already running. Try again shortly.'**
  String get nightscoutErrorSyncInProgress;

  /// No description provided for @nightscoutErrorSyncInterrupted.
  ///
  /// In en, this message translates to:
  /// **'The sync was interrupted before it finished. Data already saved is kept, and the next sync continues.'**
  String get nightscoutErrorSyncInterrupted;

  /// No description provided for @nightscoutErrorUnexpected.
  ///
  /// In en, this message translates to:
  /// **'Something went wrong. Please try again.'**
  String get nightscoutErrorUnexpected;

  /// No description provided for @nightscoutSyncThrottled.
  ///
  /// In en, this message translates to:
  /// **'Please wait {seconds} seconds before syncing again.'**
  String nightscoutSyncThrottled(int seconds);

  /// No description provided for @nightscoutSyncThrottledShort.
  ///
  /// In en, this message translates to:
  /// **'Please wait a minute before syncing again.'**
  String get nightscoutSyncThrottledShort;

  /// No description provided for @nightscoutSyncDone.
  ///
  /// In en, this message translates to:
  /// **'Sync complete.'**
  String get nightscoutSyncDone;

  /// No description provided for @nightscoutSyncNoNewData.
  ///
  /// In en, this message translates to:
  /// **'No new data since the last sync.'**
  String get nightscoutSyncNoNewData;

  /// No description provided for @nightscoutSyncPartial.
  ///
  /// In en, this message translates to:
  /// **'Part of the data was synced. Sync again to continue.'**
  String get nightscoutSyncPartial;

  /// No description provided for @nightscoutSyncFailed.
  ///
  /// In en, this message translates to:
  /// **'Sync didn\'t finish. Please try again later.'**
  String get nightscoutSyncFailed;

  /// No description provided for @nightscoutConnectedNotice.
  ///
  /// In en, this message translates to:
  /// **'Nightscout connected. The first sync may take a few minutes.'**
  String get nightscoutConnectedNotice;

  /// No description provided for @nightscoutDisconnectedNotice.
  ///
  /// In en, this message translates to:
  /// **'Nightscout disconnected. Readings already stored stay in RepoCare.'**
  String get nightscoutDisconnectedNotice;

  /// No description provided for @nightscoutDisconnectFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t disconnect. Please try again.'**
  String get nightscoutDisconnectFailed;

  /// No description provided for @nightscoutSiteTitle.
  ///
  /// In en, this message translates to:
  /// **'Nightscout site'**
  String get nightscoutSiteTitle;

  /// No description provided for @nightscoutConnectedSince.
  ///
  /// In en, this message translates to:
  /// **'Connected since {date}'**
  String nightscoutConnectedSince(String date);

  /// No description provided for @nightscoutStateConnected.
  ///
  /// In en, this message translates to:
  /// **'Connected, waiting for the first sync'**
  String get nightscoutStateConnected;

  /// No description provided for @nightscoutStateSyncing.
  ///
  /// In en, this message translates to:
  /// **'Syncing…'**
  String get nightscoutStateSyncing;

  /// No description provided for @nightscoutStateSynced.
  ///
  /// In en, this message translates to:
  /// **'Synced'**
  String get nightscoutStateSynced;

  /// No description provided for @nightscoutStateNoData.
  ///
  /// In en, this message translates to:
  /// **'Connected, but this site has no glucose readings'**
  String get nightscoutStateNoData;

  /// No description provided for @nightscoutStateStale.
  ///
  /// In en, this message translates to:
  /// **'Connected, but the newest reading is not current'**
  String get nightscoutStateStale;

  /// No description provided for @nightscoutStateAuthFailed.
  ///
  /// In en, this message translates to:
  /// **'Access key no longer accepted'**
  String get nightscoutStateAuthFailed;

  /// No description provided for @nightscoutStateUpstreamError.
  ///
  /// In en, this message translates to:
  /// **'Last sync failed temporarily; it will be retried automatically'**
  String get nightscoutStateUpstreamError;

  /// No description provided for @nightscoutStateUnknown.
  ///
  /// In en, this message translates to:
  /// **'Status unknown'**
  String get nightscoutStateUnknown;

  /// No description provided for @nightscoutAuthFailedNotice.
  ///
  /// In en, this message translates to:
  /// **'Nightscout no longer accepts your access key. Your stored readings are kept. Enter a new read-only key to reconnect.'**
  String get nightscoutAuthFailedNotice;

  /// No description provided for @nightscoutDisconnect.
  ///
  /// In en, this message translates to:
  /// **'Disconnect'**
  String get nightscoutDisconnect;

  /// No description provided for @nightscoutDisconnectTitle.
  ///
  /// In en, this message translates to:
  /// **'Disconnect Nightscout?'**
  String get nightscoutDisconnectTitle;

  /// No description provided for @nightscoutDisconnectMessage.
  ///
  /// In en, this message translates to:
  /// **'RepoCare will delete your access key and stop syncing. Glucose readings already stored stay in RepoCare.'**
  String get nightscoutDisconnectMessage;

  /// No description provided for @nightscoutLatestReadingTitle.
  ///
  /// In en, this message translates to:
  /// **'Latest reading'**
  String get nightscoutLatestReadingTitle;

  /// No description provided for @nightscoutNoReadingYet.
  ///
  /// In en, this message translates to:
  /// **'No glucose reading has been received yet.'**
  String get nightscoutNoReadingYet;

  /// No description provided for @nightscoutNoDataMessage.
  ///
  /// In en, this message translates to:
  /// **'Your Nightscout site has no glucose readings yet. Check that your uploader is sending data to Nightscout.'**
  String get nightscoutNoDataMessage;

  /// No description provided for @nightscoutMeasuredAt.
  ///
  /// In en, this message translates to:
  /// **'Measured {time}'**
  String nightscoutMeasuredAt(String time);

  /// No description provided for @nightscoutReadingCurrent.
  ///
  /// In en, this message translates to:
  /// **'Current'**
  String get nightscoutReadingCurrent;

  /// No description provided for @nightscoutReadingNotCurrent.
  ///
  /// In en, this message translates to:
  /// **'Not current'**
  String get nightscoutReadingNotCurrent;

  /// No description provided for @nightscoutReadingNotCurrentHint.
  ///
  /// In en, this message translates to:
  /// **'This reading is more than 15 minutes old. It does not show your glucose now.'**
  String get nightscoutReadingNotCurrentHint;

  /// No description provided for @nightscoutAgeMinutes.
  ///
  /// In en, this message translates to:
  /// **'{minutes, plural, =0{less than a minute ago} =1{1 minute ago} other{{minutes} minutes ago}}'**
  String nightscoutAgeMinutes(int minutes);

  /// No description provided for @nightscoutAgeHours.
  ///
  /// In en, this message translates to:
  /// **'{hours, plural, =1{1 hour ago} other{{hours} hours ago}}'**
  String nightscoutAgeHours(int hours);

  /// No description provided for @nightscoutAgeDays.
  ///
  /// In en, this message translates to:
  /// **'{days, plural, =1{1 day ago} other{{days} days ago}}'**
  String nightscoutAgeDays(int days);

  /// No description provided for @nightscoutSyncTitle.
  ///
  /// In en, this message translates to:
  /// **'Sync'**
  String get nightscoutSyncTitle;

  /// No description provided for @nightscoutLastSuccessfulSync.
  ///
  /// In en, this message translates to:
  /// **'Last successful sync {dateTime}'**
  String nightscoutLastSuccessfulSync(String dateTime);

  /// No description provided for @nightscoutNeverSynced.
  ///
  /// In en, this message translates to:
  /// **'Not synced yet'**
  String get nightscoutNeverSynced;

  /// No description provided for @nightscoutAutomaticSync.
  ///
  /// In en, this message translates to:
  /// **'RepoCare also syncs automatically in the background.'**
  String get nightscoutAutomaticSync;

  /// No description provided for @nightscoutSyncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get nightscoutSyncNow;

  /// No description provided for @nightscoutHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'Glucose history'**
  String get nightscoutHistoryTitle;

  /// No description provided for @nightscoutPeriodHours.
  ///
  /// In en, this message translates to:
  /// **'{hours} h'**
  String nightscoutPeriodHours(int hours);

  /// No description provided for @nightscoutHistoryEmpty.
  ///
  /// In en, this message translates to:
  /// **'No readings in this period.'**
  String get nightscoutHistoryEmpty;

  /// No description provided for @nightscoutHistoryFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t load glucose history.'**
  String get nightscoutHistoryFailed;

  /// No description provided for @nightscoutProvenanceNote.
  ///
  /// In en, this message translates to:
  /// **'Readings come from your Nightscout site and are shown as stored, in mg/dL.'**
  String get nightscoutProvenanceNote;

  /// No description provided for @nightscoutGuideTitle.
  ///
  /// In en, this message translates to:
  /// **'Set up Nightscout'**
  String get nightscoutGuideTitle;

  /// No description provided for @nightscoutGuideIntro.
  ///
  /// In en, this message translates to:
  /// **'Follow the part that matches your setup. You need a Nightscout site address and a read-only access key.'**
  String get nightscoutGuideIntro;

  /// No description provided for @nightscoutGuideCredentialsNotice.
  ///
  /// In en, this message translates to:
  /// **'RepoCare never asks for your Medtronic, Dexcom or Nightscout API-secret credentials.'**
  String get nightscoutGuideCredentialsNotice;

  /// No description provided for @nightscoutGuideGeneralTitle.
  ///
  /// In en, this message translates to:
  /// **'General setup with Nightscout Pro'**
  String get nightscoutGuideGeneralTitle;

  /// No description provided for @nightscoutGuideGeneralStep1.
  ///
  /// In en, this message translates to:
  /// **'Nightscout Pro hosting is a paid subscription. Review the plan and its price at checkout before subscribing.'**
  String get nightscoutGuideGeneralStep1;

  /// No description provided for @nightscoutGuideGeneralStep2.
  ///
  /// In en, this message translates to:
  /// **'When your site is ready, open the site link you were given and copy the full address exactly as shown. It may include a region part, so don\'t rebuild it from an example.'**
  String get nightscoutGuideGeneralStep2;

  /// No description provided for @nightscoutGuideGeneralStep3.
  ///
  /// In en, this message translates to:
  /// **'Create a dedicated access key: sign in to your site with your API secret, open the menu (three bars, top right) and choose Admin Tools.'**
  String get nightscoutGuideGeneralStep3;

  /// No description provided for @nightscoutGuideGeneralStep4.
  ///
  /// In en, this message translates to:
  /// **'Choose Add New Subject, give it a name, select only the role \"readable\", and save.'**
  String get nightscoutGuideGeneralStep4;

  /// No description provided for @nightscoutGuideGeneralStep5.
  ///
  /// In en, this message translates to:
  /// **'Copy the token string shown for the new subject.'**
  String get nightscoutGuideGeneralStep5;

  /// No description provided for @nightscoutGuideGeneralStep6.
  ///
  /// In en, this message translates to:
  /// **'In RepoCare, enter your site URL and that token.'**
  String get nightscoutGuideGeneralStep6;

  /// No description provided for @nightscoutGuideGeneralNote.
  ///
  /// In en, this message translates to:
  /// **'RepoCare has not yet checked the Admin Tools screen on sites hosted by Nightscout Pro. These steps follow the Nightscout documentation.'**
  String get nightscoutGuideGeneralNote;

  /// No description provided for @nightscoutGuideMedtronicTitle.
  ///
  /// In en, this message translates to:
  /// **'Medtronic'**
  String get nightscoutGuideMedtronicTitle;

  /// No description provided for @nightscoutGuideMedtronicStep1.
  ///
  /// In en, this message translates to:
  /// **'Medtronic data reaches Nightscout Pro from CareLink through Pro Connect.'**
  String get nightscoutGuideMedtronicStep1;

  /// No description provided for @nightscoutGuideMedtronicStep2.
  ///
  /// In en, this message translates to:
  /// **'Only eligible Medtronic setups work. This depends on your pump, sensor, phone app and country, so check before buying any hardware.'**
  String get nightscoutGuideMedtronicStep2;

  /// No description provided for @nightscoutGuideMedtronicStep3.
  ///
  /// In en, this message translates to:
  /// **'Use a separate Medtronic Care Partner (follower) account linked to the CareLink account that receives the data, not your main CareLink login.'**
  String get nightscoutGuideMedtronicStep3;

  /// No description provided for @nightscoutGuideMedtronicStep4.
  ///
  /// In en, this message translates to:
  /// **'In your Nightscout Pro account, open Site Settings → PRO CONNECT, set the source to \"Medtronic CareLink\" and check that the timezone is correct.'**
  String get nightscoutGuideMedtronicStep4;

  /// No description provided for @nightscoutGuideMedtronicStep5.
  ///
  /// In en, this message translates to:
  /// **'Choose \"Authenticate CareLink\", sign in on the official Medtronic page with the follower account, then save.'**
  String get nightscoutGuideMedtronicStep5;

  /// No description provided for @nightscoutGuideMedtronicStep6.
  ///
  /// In en, this message translates to:
  /// **'A delay of about 5 to 20 minutes is typical.'**
  String get nightscoutGuideMedtronicStep6;

  /// No description provided for @nightscoutGuideMedtronicStep7.
  ///
  /// In en, this message translates to:
  /// **'To confirm it works, compare a new reading\'s value and time in CareLink and in Nightscout. A page that loads is not proof.'**
  String get nightscoutGuideMedtronicStep7;

  /// No description provided for @nightscoutGuideMedtronicNote.
  ///
  /// In en, this message translates to:
  /// **'These Medtronic credentials are entered at Nightscout Pro only, never in RepoCare.'**
  String get nightscoutGuideMedtronicNote;

  /// No description provided for @nightscoutGuideDexcomTitle.
  ///
  /// In en, this message translates to:
  /// **'Dexcom'**
  String get nightscoutGuideDexcomTitle;

  /// No description provided for @nightscoutGuideDexcomStep1.
  ///
  /// In en, this message translates to:
  /// **'Nightscout Pro documents Dexcom Share through Pro Connect (source \"Dexcom Share\"), using your Dexcom Share account on the Nightscout Pro side.'**
  String get nightscoutGuideDexcomStep1;

  /// No description provided for @nightscoutGuideDexcomStep2.
  ///
  /// In en, this message translates to:
  /// **'Availability depends on your sensor model and country.'**
  String get nightscoutGuideDexcomStep2;

  /// No description provided for @nightscoutGuideDexcomStep3.
  ///
  /// In en, this message translates to:
  /// **'Share brings in glucose readings only, not treatments or carbs.'**
  String get nightscoutGuideDexcomStep3;

  /// No description provided for @nightscoutGuideDexcomStep4.
  ///
  /// In en, this message translates to:
  /// **'Don\'t run a second glucose uploader at the same time.'**
  String get nightscoutGuideDexcomStep4;

  /// No description provided for @nightscoutGuideDexcomNote.
  ///
  /// In en, this message translates to:
  /// **'This route is documented by Nightscout Pro but has not been tested by RepoCare.'**
  String get nightscoutGuideDexcomNote;

  /// No description provided for @nightscoutGuideExistingTitle.
  ///
  /// In en, this message translates to:
  /// **'Already have Nightscout?'**
  String get nightscoutGuideExistingTitle;

  /// No description provided for @nightscoutGuideExistingStep1.
  ///
  /// In en, this message translates to:
  /// **'Copy your site URL exactly as shown.'**
  String get nightscoutGuideExistingStep1;

  /// No description provided for @nightscoutGuideExistingStep2.
  ///
  /// In en, this message translates to:
  /// **'Create a read-only access key in Admin Tools with the role \"readable\".'**
  String get nightscoutGuideExistingStep2;

  /// No description provided for @nightscoutGuideLinkAccountSetup.
  ///
  /// In en, this message translates to:
  /// **'Nightscout Pro: account setup'**
  String get nightscoutGuideLinkAccountSetup;

  /// No description provided for @nightscoutGuideLinkMedtronic.
  ///
  /// In en, this message translates to:
  /// **'Nightscout Pro: Medtronic'**
  String get nightscoutGuideLinkMedtronic;

  /// No description provided for @nightscoutGuideLinkDexcom.
  ///
  /// In en, this message translates to:
  /// **'Nightscout Pro: Dexcom'**
  String get nightscoutGuideLinkDexcom;

  /// No description provided for @nightscoutGuideLinkAdminTools.
  ///
  /// In en, this message translates to:
  /// **'Nightscout documentation: Admin Tools'**
  String get nightscoutGuideLinkAdminTools;

  /// No description provided for @nightscoutGuideLinkFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t open the link.'**
  String get nightscoutGuideLinkFailed;

  /// No description provided for @glucoseHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'Glucose history'**
  String get glucoseHistoryTitle;

  /// No description provided for @glucoseHistoryWindow.
  ///
  /// In en, this message translates to:
  /// **'Showing {from} – {to}'**
  String glucoseHistoryWindow(String from, String to);

  /// No description provided for @glucoseHistoryEarlier.
  ///
  /// In en, this message translates to:
  /// **'Earlier'**
  String get glucoseHistoryEarlier;

  /// No description provided for @glucoseHistoryLater.
  ///
  /// In en, this message translates to:
  /// **'Later'**
  String get glucoseHistoryLater;

  /// No description provided for @glucoseHistoryEmpty.
  ///
  /// In en, this message translates to:
  /// **'No glucose readings in this period.'**
  String get glucoseHistoryEmpty;

  /// No description provided for @glucoseHistoryFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t load the glucose history. Pull down to try again.'**
  String get glucoseHistoryFailed;

  /// No description provided for @glucoseHistorySources.
  ///
  /// In en, this message translates to:
  /// **'Data from: {sources}'**
  String glucoseHistorySources(String sources);

  /// No description provided for @glucoseSourceNightscout.
  ///
  /// In en, this message translates to:
  /// **'Nightscout'**
  String get glucoseSourceNightscout;

  /// No description provided for @glucoseSourceCareLinkImport.
  ///
  /// In en, this message translates to:
  /// **'CareLink CSV import'**
  String get glucoseSourceCareLinkImport;

  /// No description provided for @glucoseHistoryMeterNote.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 fingerstick meter reading in this period is not part of the sensor line.} other{{count} fingerstick meter readings in this period are not part of the sensor line.}}'**
  String glucoseHistoryMeterNote(int count);

  /// No description provided for @glucoseHistoryUncertainNote.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 value differs between your sources at the same time and is not counted.} other{{count} values differ between your sources at the same time and are not counted.}}'**
  String glucoseHistoryUncertainNote(int count);

  /// No description provided for @glucoseHistoryImportedNote.
  ///
  /// In en, this message translates to:
  /// **'Imported data is a copy of your export. It is not live and changes only when you import again.'**
  String get glucoseHistoryImportedNote;

  /// No description provided for @glucoseSourcesTitle.
  ///
  /// In en, this message translates to:
  /// **'Your glucose data sources'**
  String get glucoseSourcesTitle;

  /// No description provided for @glucoseSourceLastImport.
  ///
  /// In en, this message translates to:
  /// **'Last import: {date}'**
  String glucoseSourceLastImport(String date);

  /// No description provided for @glucoseSourceLastSync.
  ///
  /// In en, this message translates to:
  /// **'Last successful sync: {date}'**
  String glucoseSourceLastSync(String date);

  /// No description provided for @glucoseSourceCoverage.
  ///
  /// In en, this message translates to:
  /// **'Readings from {from} to {to}'**
  String glucoseSourceCoverage(String from, String to);

  /// No description provided for @glucoseSourceTimeZone.
  ///
  /// In en, this message translates to:
  /// **'Time zone: {zone}'**
  String glucoseSourceTimeZone(String zone);

  /// No description provided for @glucoseSourceImportedNotLive.
  ///
  /// In en, this message translates to:
  /// **'Imported · not live'**
  String get glucoseSourceImportedNotLive;

  /// No description provided for @glucoseSourcesFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t load your data sources.'**
  String get glucoseSourcesFailed;

  /// No description provided for @glucoseInsightsChooseSource.
  ///
  /// In en, this message translates to:
  /// **'Add your glucose data in one of two ways.'**
  String get glucoseInsightsChooseSource;

  /// No description provided for @careLinkImportOptionTitle.
  ///
  /// In en, this message translates to:
  /// **'Import a CareLink CSV file'**
  String get careLinkImportOptionTitle;

  /// No description provided for @careLinkImportOptionBody.
  ///
  /// In en, this message translates to:
  /// **'No Nightscout account? Export your data from Medtronic CareLink as a CSV file and import it here.'**
  String get careLinkImportOptionBody;

  /// No description provided for @careLinkImportAction.
  ///
  /// In en, this message translates to:
  /// **'Import CareLink CSV'**
  String get careLinkImportAction;

  /// No description provided for @careLinkExportGuideLink.
  ///
  /// In en, this message translates to:
  /// **'How to export your glucose data?'**
  String get careLinkExportGuideLink;

  /// No description provided for @nightscoutOptionTitle.
  ///
  /// In en, this message translates to:
  /// **'Connect Nightscout'**
  String get nightscoutOptionTitle;

  /// No description provided for @careLinkImportTitle.
  ///
  /// In en, this message translates to:
  /// **'Import CareLink CSV'**
  String get careLinkImportTitle;

  /// No description provided for @careLinkImportIntro.
  ///
  /// In en, this message translates to:
  /// **'Choose the CSV file you exported from CareLink Personal. RepoCare reads sensor glucose, meter readings, carbohydrate entries and delivered boluses.'**
  String get careLinkImportIntro;

  /// No description provided for @careLinkPrivacyNote.
  ///
  /// In en, this message translates to:
  /// **'The file is read on RepoCare\'s server and then discarded; it is not stored. Your file name is not sent.'**
  String get careLinkPrivacyNote;

  /// No description provided for @careLinkChooseFile.
  ///
  /// In en, this message translates to:
  /// **'Choose CSV file'**
  String get careLinkChooseFile;

  /// No description provided for @careLinkChangeFile.
  ///
  /// In en, this message translates to:
  /// **'Choose another file'**
  String get careLinkChangeFile;

  /// No description provided for @careLinkSelectedFile.
  ///
  /// In en, this message translates to:
  /// **'Selected file: {name}'**
  String careLinkSelectedFile(String name);

  /// No description provided for @careLinkTimeZoneTitle.
  ///
  /// In en, this message translates to:
  /// **'Time zone of the export'**
  String get careLinkTimeZoneTitle;

  /// No description provided for @careLinkTimeZoneHelp.
  ///
  /// In en, this message translates to:
  /// **'CareLink lists times as your pump showed them. Choose the time zone your pump clock was set to.'**
  String get careLinkTimeZoneHelp;

  /// No description provided for @careLinkTimeZoneHint.
  ///
  /// In en, this message translates to:
  /// **'Choose a time zone'**
  String get careLinkTimeZoneHint;

  /// No description provided for @careLinkTimeZoneConfirm.
  ///
  /// In en, this message translates to:
  /// **'My pump clock was set to this time zone for the whole export.'**
  String get careLinkTimeZoneConfirm;

  /// No description provided for @careLinkImportSubmit.
  ///
  /// In en, this message translates to:
  /// **'Import'**
  String get careLinkImportSubmit;

  /// No description provided for @careLinkUploading.
  ///
  /// In en, this message translates to:
  /// **'Uploading… {percent}%'**
  String careLinkUploading(int percent);

  /// No description provided for @careLinkProcessing.
  ///
  /// In en, this message translates to:
  /// **'Reading and saving your data… This can take up to a minute.'**
  String get careLinkProcessing;

  /// No description provided for @careLinkSummaryTitle.
  ///
  /// In en, this message translates to:
  /// **'Import summary'**
  String get careLinkSummaryTitle;

  /// No description provided for @careLinkResultSucceeded.
  ///
  /// In en, this message translates to:
  /// **'Import complete.'**
  String get careLinkResultSucceeded;

  /// No description provided for @careLinkResultAlreadyImported.
  ///
  /// In en, this message translates to:
  /// **'This export was already imported. Nothing new was added.'**
  String get careLinkResultAlreadyImported;

  /// No description provided for @careLinkResultPartial.
  ///
  /// In en, this message translates to:
  /// **'The import could not be saved completely. Try again; nothing will be counted twice.'**
  String get careLinkResultPartial;

  /// No description provided for @careLinkRetry.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get careLinkRetry;

  /// No description provided for @careLinkCountAccepted.
  ///
  /// In en, this message translates to:
  /// **'New records: {count}'**
  String careLinkCountAccepted(int count);

  /// No description provided for @careLinkCountUpdated.
  ///
  /// In en, this message translates to:
  /// **'Updated records: {count}'**
  String careLinkCountUpdated(int count);

  /// No description provided for @careLinkCountDuplicate.
  ///
  /// In en, this message translates to:
  /// **'Already imported: {count}'**
  String careLinkCountDuplicate(int count);

  /// No description provided for @careLinkCountUnsupported.
  ///
  /// In en, this message translates to:
  /// **'Rows not imported (basal, alerts, daily totals and similar): {count}'**
  String careLinkCountUnsupported(int count);

  /// No description provided for @careLinkCountUncertain.
  ///
  /// In en, this message translates to:
  /// **'Held back as uncertain: {count}'**
  String careLinkCountUncertain(int count);

  /// No description provided for @careLinkCountRejected.
  ///
  /// In en, this message translates to:
  /// **'Rejected: {count}'**
  String careLinkCountRejected(int count);

  /// No description provided for @careLinkCountFailed.
  ///
  /// In en, this message translates to:
  /// **'Not saved: {count}'**
  String careLinkCountFailed(int count);

  /// No description provided for @careLinkObservedSpan.
  ///
  /// In en, this message translates to:
  /// **'Sensor readings from {from} to {to}'**
  String careLinkObservedSpan(String from, String to);

  /// No description provided for @careLinkUsedTimeZone.
  ///
  /// In en, this message translates to:
  /// **'Time zone used: {zone}'**
  String careLinkUsedTimeZone(String zone);

  /// No description provided for @careLinkInsulinIncomplete.
  ///
  /// In en, this message translates to:
  /// **'Insulin totals are incomplete: the export lists basal and automatic insulin only as daily totals, which are not imported.'**
  String get careLinkInsulinIncomplete;

  /// No description provided for @careLinkViewInsights.
  ///
  /// In en, this message translates to:
  /// **'View Glucose'**
  String get careLinkViewInsights;

  /// No description provided for @careLinkTimeZoneMismatchTitle.
  ///
  /// In en, this message translates to:
  /// **'Different time zone'**
  String get careLinkTimeZoneMismatchTitle;

  /// No description provided for @careLinkTimeZoneMismatchMessage.
  ///
  /// In en, this message translates to:
  /// **'Earlier imports from this pump used {previous}. Import this file with {selected}? Its times will be read in {selected}.'**
  String careLinkTimeZoneMismatchMessage(String previous, String selected);

  /// No description provided for @careLinkTimeZoneMismatchConfirm.
  ///
  /// In en, this message translates to:
  /// **'Import anyway'**
  String get careLinkTimeZoneMismatchConfirm;

  /// No description provided for @careLinkErrorNotAvailable.
  ///
  /// In en, this message translates to:
  /// **'CSV import is not available yet.'**
  String get careLinkErrorNotAvailable;

  /// No description provided for @careLinkErrorNetwork.
  ///
  /// In en, this message translates to:
  /// **'No connection to RepoCare. Check your internet and try again.'**
  String get careLinkErrorNetwork;

  /// No description provided for @careLinkErrorSession.
  ///
  /// In en, this message translates to:
  /// **'Your session has expired. Please sign in again.'**
  String get careLinkErrorSession;

  /// No description provided for @careLinkErrorUnsupportedFile.
  ///
  /// In en, this message translates to:
  /// **'Choose a CareLink CSV file (.csv). Archives, spreadsheets and PDFs can\'t be imported.'**
  String get careLinkErrorUnsupportedFile;

  /// No description provided for @careLinkErrorTooLarge.
  ///
  /// In en, this message translates to:
  /// **'This file is larger than 5 MB. Export a shorter period.'**
  String get careLinkErrorTooLarge;

  /// No description provided for @careLinkErrorEmpty.
  ///
  /// In en, this message translates to:
  /// **'This file is empty.'**
  String get careLinkErrorEmpty;

  /// No description provided for @careLinkErrorEncoding.
  ///
  /// In en, this message translates to:
  /// **'This file isn\'t a text CSV export.'**
  String get careLinkErrorEncoding;

  /// No description provided for @careLinkErrorNotCareLink.
  ///
  /// In en, this message translates to:
  /// **'This file doesn\'t look like a CareLink Personal CSV export.'**
  String get careLinkErrorNotCareLink;

  /// No description provided for @careLinkErrorUnit.
  ///
  /// In en, this message translates to:
  /// **'This export uses mmol/L. Only mg/dL exports can be imported for now.'**
  String get careLinkErrorUnit;

  /// No description provided for @careLinkErrorDateFormat.
  ///
  /// In en, this message translates to:
  /// **'The dates in this export couldn\'t be read.'**
  String get careLinkErrorDateFormat;

  /// No description provided for @careLinkErrorClockChanged.
  ///
  /// In en, this message translates to:
  /// **'Your pump clock was changed during this period, so its times can\'t be converted reliably. Export a period without a clock change.'**
  String get careLinkErrorClockChanged;

  /// No description provided for @careLinkErrorTooLong.
  ///
  /// In en, this message translates to:
  /// **'This export covers too long a period. Export at most 90 days.'**
  String get careLinkErrorTooLong;

  /// No description provided for @careLinkErrorNoData.
  ///
  /// In en, this message translates to:
  /// **'This export contains no glucose readings, carbohydrate entries or delivered boluses.'**
  String get careLinkErrorNoData;

  /// No description provided for @careLinkErrorTimeZone.
  ///
  /// In en, this message translates to:
  /// **'Choose a valid time zone.'**
  String get careLinkErrorTimeZone;

  /// No description provided for @careLinkErrorInProgress.
  ///
  /// In en, this message translates to:
  /// **'Another import is running. Please wait a moment and try again.'**
  String get careLinkErrorInProgress;

  /// No description provided for @careLinkErrorUnexpected.
  ///
  /// In en, this message translates to:
  /// **'Something went wrong. Please try again.'**
  String get careLinkErrorUnexpected;

  /// No description provided for @careLinkGuideTitle.
  ///
  /// In en, this message translates to:
  /// **'Export your CareLink data'**
  String get careLinkGuideTitle;

  /// No description provided for @careLinkGuideIntro.
  ///
  /// In en, this message translates to:
  /// **'Medtronic CareLink Personal can export your pump and sensor data as a CSV file. RepoCare never asks for your CareLink password.'**
  String get careLinkGuideIntro;

  /// No description provided for @careLinkGuideStepLabel.
  ///
  /// In en, this message translates to:
  /// **'Step {number}'**
  String careLinkGuideStepLabel(int number);

  /// No description provided for @careLinkGuideStep1.
  ///
  /// In en, this message translates to:
  /// **'Open CareLink Personal and sign in with your own Medtronic account.'**
  String get careLinkGuideStep1;

  /// No description provided for @careLinkGuideStep2.
  ///
  /// In en, this message translates to:
  /// **'Open Reports.'**
  String get careLinkGuideStep2;

  /// No description provided for @careLinkGuideStep3.
  ///
  /// In en, this message translates to:
  /// **'Choose the dates you want (for example the last 30 days) and select Data Export (CSV).'**
  String get careLinkGuideStep3;

  /// No description provided for @careLinkGuideStep4.
  ///
  /// In en, this message translates to:
  /// **'Save the CSV file, then come back to RepoCare and choose Import CareLink CSV.'**
  String get careLinkGuideStep4;

  /// No description provided for @careLinkGuideOpenCareLink.
  ///
  /// In en, this message translates to:
  /// **'Open CareLink Personal'**
  String get careLinkGuideOpenCareLink;

  /// No description provided for @glucoseAnalyticsTitle.
  ///
  /// In en, this message translates to:
  /// **'Glucose summary'**
  String get glucoseAnalyticsTitle;

  /// No description provided for @glucoseAnalyticsDays.
  ///
  /// In en, this message translates to:
  /// **'{days} days'**
  String glucoseAnalyticsDays(int days);

  /// No description provided for @glucoseAnalyticsFailed.
  ///
  /// In en, this message translates to:
  /// **'The glucose summary could not be loaded. Pull down to try again.'**
  String get glucoseAnalyticsFailed;

  /// No description provided for @glucoseAnalyticsEmpty.
  ///
  /// In en, this message translates to:
  /// **'No sensor (CGM) readings in this period.'**
  String get glucoseAnalyticsEmpty;

  /// No description provided for @glucoseAnalyticsPeriod.
  ///
  /// In en, this message translates to:
  /// **'{start} – {end}'**
  String glucoseAnalyticsPeriod(String start, String end);

  /// No description provided for @glucoseAnalyticsTimeZone.
  ///
  /// In en, this message translates to:
  /// **'Local days and hours in {zone}'**
  String glucoseAnalyticsTimeZone(String zone);

  /// No description provided for @glucoseAnalyticsSourceImported.
  ///
  /// In en, this message translates to:
  /// **'From {source}: imported history, not live'**
  String glucoseAnalyticsSourceImported(String source);

  /// No description provided for @glucoseAnalyticsSourceSynced.
  ///
  /// In en, this message translates to:
  /// **'From {source}, last synced {date}'**
  String glucoseAnalyticsSourceSynced(String source, String date);

  /// No description provided for @glucoseAnalyticsMultipleSources.
  ///
  /// In en, this message translates to:
  /// **'More than one source covers these days. Their readings are never added together: the source with the most readings in the period is used.'**
  String get glucoseAnalyticsMultipleSources;

  /// No description provided for @glucoseAnalyticsPartial.
  ///
  /// In en, this message translates to:
  /// **'The period is not complete: only time up to the latest reading is counted.'**
  String get glucoseAnalyticsPartial;

  /// No description provided for @glucoseAnalyticsSpan.
  ///
  /// In en, this message translates to:
  /// **'Readings from {first} to {last}'**
  String glucoseAnalyticsSpan(String first, String last);

  /// No description provided for @glucoseAnalyticsCoverage.
  ///
  /// In en, this message translates to:
  /// **'Sensor data for {percent} of the observed time ({count} readings)'**
  String glucoseAnalyticsCoverage(String percent, int count);

  /// No description provided for @glucoseAnalyticsGaps.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 gap longer than 15 minutes} other{{count} gaps longer than 15 minutes}}'**
  String glucoseAnalyticsGaps(int count);

  /// No description provided for @glucoseAnalyticsRepresentative.
  ///
  /// In en, this message translates to:
  /// **'Enough data for a representative summary (at least 14 days with 70% sensor data).'**
  String get glucoseAnalyticsRepresentative;

  /// No description provided for @glucoseAnalyticsDescriptive.
  ///
  /// In en, this message translates to:
  /// **'These figures describe the available readings only. A representative summary needs at least 14 days with 70% sensor data.'**
  String get glucoseAnalyticsDescriptive;

  /// No description provided for @glucoseAnalyticsMean.
  ///
  /// In en, this message translates to:
  /// **'Average glucose'**
  String get glucoseAnalyticsMean;

  /// No description provided for @glucoseAnalyticsSd.
  ///
  /// In en, this message translates to:
  /// **'Standard deviation'**
  String get glucoseAnalyticsSd;

  /// No description provided for @glucoseAnalyticsCv.
  ///
  /// In en, this message translates to:
  /// **'Variability (CV)'**
  String get glucoseAnalyticsCv;

  /// No description provided for @glucoseAnalyticsGmi.
  ///
  /// In en, this message translates to:
  /// **'GMI (estimate)'**
  String get glucoseAnalyticsGmi;

  /// No description provided for @glucoseAnalyticsGmiNote.
  ///
  /// In en, this message translates to:
  /// **'GMI estimates A1C from average sensor glucose. It is not a laboratory HbA1c result.'**
  String get glucoseAnalyticsGmiNote;

  /// No description provided for @glucoseAnalyticsGmiSuppressed.
  ///
  /// In en, this message translates to:
  /// **'GMI is shown only for at least 14 days with 70% sensor data.'**
  String get glucoseAnalyticsGmiSuppressed;

  /// No description provided for @glucoseAnalyticsMgDl.
  ///
  /// In en, this message translates to:
  /// **'{value} mg/dL'**
  String glucoseAnalyticsMgDl(String value);

  /// No description provided for @glucoseAnalyticsRangesTitle.
  ///
  /// In en, this message translates to:
  /// **'Time in ranges'**
  String get glucoseAnalyticsRangesTitle;

  /// No description provided for @glucoseAnalyticsBandVeryHigh.
  ///
  /// In en, this message translates to:
  /// **'Very high (above 250)'**
  String get glucoseAnalyticsBandVeryHigh;

  /// No description provided for @glucoseAnalyticsBandHigh.
  ///
  /// In en, this message translates to:
  /// **'High (181–250)'**
  String get glucoseAnalyticsBandHigh;

  /// No description provided for @glucoseAnalyticsBandInRange.
  ///
  /// In en, this message translates to:
  /// **'In range (70–180)'**
  String get glucoseAnalyticsBandInRange;

  /// No description provided for @glucoseAnalyticsBandLow.
  ///
  /// In en, this message translates to:
  /// **'Low (54–69)'**
  String get glucoseAnalyticsBandLow;

  /// No description provided for @glucoseAnalyticsBandVeryLow.
  ///
  /// In en, this message translates to:
  /// **'Very low (below 54)'**
  String get glucoseAnalyticsBandVeryLow;

  /// No description provided for @glucoseAnalyticsRangesNote.
  ///
  /// In en, this message translates to:
  /// **'Share of sensor readings, mg/dL. Standard ranges from the 2019 international consensus, not personal targets.'**
  String get glucoseAnalyticsRangesNote;

  /// No description provided for @glucoseAnalyticsPatternsTitle.
  ///
  /// In en, this message translates to:
  /// **'Recurring patterns'**
  String get glucoseAnalyticsPatternsTitle;

  /// No description provided for @glucoseAnalyticsPatternLow.
  ///
  /// In en, this message translates to:
  /// **'Lows (below 70) starting {start}–{end} on {days} of {eligible} days'**
  String glucoseAnalyticsPatternLow(
    String start,
    String end,
    int days,
    int eligible,
  );

  /// No description provided for @glucoseAnalyticsPatternHigh.
  ///
  /// In en, this message translates to:
  /// **'Highs (above 250) starting {start}–{end} on {days} of {eligible} days'**
  String glucoseAnalyticsPatternHigh(
    String start,
    String end,
    int days,
    int eligible,
  );

  /// No description provided for @glucoseAnalyticsPatternsNone.
  ///
  /// In en, this message translates to:
  /// **'No recurring lows or highs were found in this period.'**
  String get glucoseAnalyticsPatternsNone;

  /// No description provided for @glucoseAnalyticsPatternsInsufficient.
  ///
  /// In en, this message translates to:
  /// **'Not enough data to check every time of day for recurring patterns.'**
  String get glucoseAnalyticsPatternsInsufficient;

  /// No description provided for @glucoseAnalyticsPatternsNote.
  ///
  /// In en, this message translates to:
  /// **'Patterns describe past data only: episodes of at least 15 minutes that recur on several days. They are not predictions or treatment advice.'**
  String get glucoseAnalyticsPatternsNote;

  /// No description provided for @glucoseAnalyticsComparisonTitle.
  ///
  /// In en, this message translates to:
  /// **'Compared with the previous {days} days'**
  String glucoseAnalyticsComparisonTitle(int days);

  /// No description provided for @glucoseAnalyticsNoPrior.
  ///
  /// In en, this message translates to:
  /// **'No data for the previous period.'**
  String get glucoseAnalyticsNoPrior;

  /// No description provided for @glucoseAnalyticsDeltaMean.
  ///
  /// In en, this message translates to:
  /// **'Average glucose: {value} mg/dL'**
  String glucoseAnalyticsDeltaMean(String value);

  /// No description provided for @glucoseAnalyticsDeltaTir.
  ///
  /// In en, this message translates to:
  /// **'Time in range: {value} percentage points'**
  String glucoseAnalyticsDeltaTir(String value);

  /// No description provided for @glucoseAnalyticsDeltaTbr.
  ///
  /// In en, this message translates to:
  /// **'Time below range: {value} percentage points'**
  String glucoseAnalyticsDeltaTbr(String value);

  /// No description provided for @glucoseAnalyticsDeltaTar.
  ///
  /// In en, this message translates to:
  /// **'Time above range: {value} percentage points'**
  String glucoseAnalyticsDeltaTar(String value);

  /// No description provided for @glucoseAnalyticsPreviousCoverage.
  ///
  /// In en, this message translates to:
  /// **'Previous period sensor data: {percent}'**
  String glucoseAnalyticsPreviousCoverage(String percent);

  /// No description provided for @glucoseAnalyticsComparisonLimited.
  ///
  /// In en, this message translates to:
  /// **'At least one period has too little data, so these differences describe the available readings only.'**
  String get glucoseAnalyticsComparisonLimited;

  /// No description provided for @glucoseAnalyticsTreatmentsTitle.
  ///
  /// In en, this message translates to:
  /// **'Insulin and carbohydrates (context)'**
  String get glucoseAnalyticsTreatmentsTitle;

  /// No description provided for @glucoseAnalyticsTreatmentsRow.
  ///
  /// In en, this message translates to:
  /// **'{source}: {boluses} boluses, {units} U delivered; {entries} carbohydrate entries, {grams} g'**
  String glucoseAnalyticsTreatmentsRow(
    String source,
    int boluses,
    String units,
    int entries,
    String grams,
  );

  /// No description provided for @glucoseAnalyticsTreatmentsSeparate.
  ///
  /// In en, this message translates to:
  /// **'Sources are listed separately because their entries are not confirmed to be the same.'**
  String get glucoseAnalyticsTreatmentsSeparate;

  /// No description provided for @glucoseAnalyticsTreatmentsNote.
  ///
  /// In en, this message translates to:
  /// **'Bolus insulin only. Basal insulin is not included, so this is not a total daily dose.'**
  String get glucoseAnalyticsTreatmentsNote;

  /// No description provided for @glucoseAnalyticsMeterNote.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 fingerstick meter reading is not part of these sensor figures.} other{{count} fingerstick meter readings are not part of these sensor figures.}}'**
  String glucoseAnalyticsMeterNote(int count);

  /// No description provided for @glucoseAnalyticsDaysTitle.
  ///
  /// In en, this message translates to:
  /// **'Day by day'**
  String get glucoseAnalyticsDaysTitle;

  /// No description provided for @glucoseAnalyticsDayRow.
  ///
  /// In en, this message translates to:
  /// **'Average {mean} mg/dL · in range {tir} · data {coverage}'**
  String glucoseAnalyticsDayRow(String mean, String tir, String coverage);

  /// No description provided for @glucoseAnalyticsPartialDay.
  ///
  /// In en, this message translates to:
  /// **'partial day'**
  String get glucoseAnalyticsPartialDay;

  /// No description provided for @glucoseAnalyticsNoData.
  ///
  /// In en, this message translates to:
  /// **'No data'**
  String get glucoseAnalyticsNoData;

  /// No description provided for @glucoseAnalyticsHoursTitle.
  ///
  /// In en, this message translates to:
  /// **'Time of day'**
  String get glucoseAnalyticsHoursTitle;

  /// No description provided for @glucoseAnalyticsHourRow.
  ///
  /// In en, this message translates to:
  /// **'Median {median} mg/dL · in range {tir}'**
  String glucoseAnalyticsHourRow(String median, String tir);

  /// No description provided for @glucoseAnalyticsSourceAuto.
  ///
  /// In en, this message translates to:
  /// **'Automatic'**
  String get glucoseAnalyticsSourceAuto;

  /// No description provided for @glucoseAnalyticsExcludedAfterEnd.
  ///
  /// In en, this message translates to:
  /// **'{source} has {count, plural, =1{1 newer reading} other{{count} newer readings}} after this data ends. They are not included; choose {source} to see them.'**
  String glucoseAnalyticsExcludedAfterEnd(String source, int count);

  /// No description provided for @glucoseAnalyticsExcludedInGaps.
  ///
  /// In en, this message translates to:
  /// **'{source} has {count, plural, =1{1 reading} other{{count} readings}} during gaps in this data. They are not included; choose {source} to see them.'**
  String glucoseAnalyticsExcludedInGaps(String source, int count);

  /// No description provided for @mealsTitle.
  ///
  /// In en, this message translates to:
  /// **'Meals'**
  String get mealsTitle;

  /// No description provided for @mealsLogMeal.
  ///
  /// In en, this message translates to:
  /// **'Log meal'**
  String get mealsLogMeal;

  /// No description provided for @mealsMyMeals.
  ///
  /// In en, this message translates to:
  /// **'My meals'**
  String get mealsMyMeals;

  /// No description provided for @mealsPromptsFailed.
  ///
  /// In en, this message translates to:
  /// **'Meal suggestions could not be loaded.'**
  String get mealsPromptsFailed;

  /// No description provided for @mealsSuggestionTitle.
  ///
  /// In en, this message translates to:
  /// **'{grams} carbohydrates recorded {ago}. What did you eat?'**
  String mealsSuggestionTitle(String grams, String ago);

  /// No description provided for @mealsSuggestionNote.
  ///
  /// In en, this message translates to:
  /// **'This is the recorded carbohydrate amount, not verified nutrition. It may not be a meal.'**
  String get mealsSuggestionNote;

  /// No description provided for @mealsSuggestionLinkQuestion.
  ///
  /// In en, this message translates to:
  /// **'Is this your logged {meal} at {time}?'**
  String mealsSuggestionLinkQuestion(String meal, String time);

  /// No description provided for @mealsSuggestionLink.
  ///
  /// In en, this message translates to:
  /// **'Yes, link it'**
  String get mealsSuggestionLink;

  /// No description provided for @mealsSuggestionWhatDidYouEat.
  ///
  /// In en, this message translates to:
  /// **'Choose meal'**
  String get mealsSuggestionWhatDidYouEat;

  /// No description provided for @mealsSuggestionNotAMeal.
  ///
  /// In en, this message translates to:
  /// **'Not a meal'**
  String get mealsSuggestionNotAMeal;

  /// No description provided for @mealsSuggestionMore.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 more recent entry} other{{count} more recent entries}}'**
  String mealsSuggestionMore(int count);

  /// No description provided for @mealsSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get mealsSkip;

  /// No description provided for @mealsActionFailed.
  ///
  /// In en, this message translates to:
  /// **'That did not work. Please try again.'**
  String get mealsActionFailed;

  /// No description provided for @mealsUnnamed.
  ///
  /// In en, this message translates to:
  /// **'Meal'**
  String get mealsUnnamed;

  /// No description provided for @mealsQuestionHigh.
  ///
  /// In en, this message translates to:
  /// **'We observed higher glucose after {meal} between {from} and {to}. Did you eat anything else during this time?'**
  String mealsQuestionHigh(String meal, String from, String to);

  /// No description provided for @mealsQuestionLow.
  ///
  /// In en, this message translates to:
  /// **'We observed lower glucose after {meal} between {from} and {to}. Was there other food, activity, insulin or anything else during this time?'**
  String mealsQuestionLow(String meal, String from, String to);

  /// No description provided for @mealsQuestionAnswer.
  ///
  /// In en, this message translates to:
  /// **'Answer'**
  String get mealsQuestionAnswer;

  /// No description provided for @mealsContextTitle.
  ///
  /// In en, this message translates to:
  /// **'Anything else around this meal?'**
  String get mealsContextTitle;

  /// No description provided for @mealsContextNote.
  ///
  /// In en, this message translates to:
  /// **'Optional. Your answer describes what happened; it does not prove a cause.'**
  String get mealsContextNote;

  /// No description provided for @mealsAnswerAdditionalFood.
  ///
  /// In en, this message translates to:
  /// **'I ate something else'**
  String get mealsAnswerAdditionalFood;

  /// No description provided for @mealsAnswerNoAdditionalFood.
  ///
  /// In en, this message translates to:
  /// **'No additional food or other factor'**
  String get mealsAnswerNoAdditionalFood;

  /// No description provided for @mealsAnswerOtherFactor.
  ///
  /// In en, this message translates to:
  /// **'Another factor'**
  String get mealsAnswerOtherFactor;

  /// No description provided for @mealsAnswerNotSure.
  ///
  /// In en, this message translates to:
  /// **'Not sure'**
  String get mealsAnswerNotSure;

  /// No description provided for @mealsFoodTimeUnknown.
  ///
  /// In en, this message translates to:
  /// **'Time not known'**
  String get mealsFoodTimeUnknown;

  /// No description provided for @mealsFoodTimeAbout.
  ///
  /// In en, this message translates to:
  /// **'At about {time}'**
  String mealsFoodTimeAbout(String time);

  /// No description provided for @mealsFoodTimePick.
  ///
  /// In en, this message translates to:
  /// **'Set approximate time'**
  String get mealsFoodTimePick;

  /// No description provided for @mealsFoodDescription.
  ///
  /// In en, this message translates to:
  /// **'What was it? (optional)'**
  String get mealsFoodDescription;

  /// No description provided for @mealsNoteLabel.
  ///
  /// In en, this message translates to:
  /// **'Note (optional)'**
  String get mealsNoteLabel;

  /// No description provided for @mealsFactorActivity.
  ///
  /// In en, this message translates to:
  /// **'Activity'**
  String get mealsFactorActivity;

  /// No description provided for @mealsFactorInsulin.
  ///
  /// In en, this message translates to:
  /// **'Additional insulin'**
  String get mealsFactorInsulin;

  /// No description provided for @mealsFactorIllness.
  ///
  /// In en, this message translates to:
  /// **'Illness or stress'**
  String get mealsFactorIllness;

  /// No description provided for @mealsFactorDevice.
  ///
  /// In en, this message translates to:
  /// **'Pump or sensor issue'**
  String get mealsFactorDevice;

  /// No description provided for @mealsFactorOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get mealsFactorOther;

  /// No description provided for @mealsSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get mealsSave;

  /// No description provided for @mealsCancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get mealsCancel;

  /// No description provided for @mealsRetry.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get mealsRetry;

  /// No description provided for @mealsGrams.
  ///
  /// In en, this message translates to:
  /// **'{value} g'**
  String mealsGrams(String value);

  /// No description provided for @mealsGramsUnit.
  ///
  /// In en, this message translates to:
  /// **'g'**
  String get mealsGramsUnit;

  /// No description provided for @mealsJustNow.
  ///
  /// In en, this message translates to:
  /// **'just now'**
  String get mealsJustNow;

  /// No description provided for @mealsMinutesAgo.
  ///
  /// In en, this message translates to:
  /// **'{minutes, plural, =1{1 minute ago} other{{minutes} minutes ago}}'**
  String mealsMinutesAgo(int minutes);

  /// No description provided for @mealsHoursAgo.
  ///
  /// In en, this message translates to:
  /// **'{hours, plural, =1{1 hour ago} other{{hours} hours ago}}'**
  String mealsHoursAgo(int hours);

  /// No description provided for @mealsRecordedEntry.
  ///
  /// In en, this message translates to:
  /// **'Recorded entry: {grams} carbohydrates at {time}.'**
  String mealsRecordedEntry(String grams, String time);

  /// No description provided for @mealsWhichMeal.
  ///
  /// In en, this message translates to:
  /// **'Which meal?'**
  String get mealsWhichMeal;

  /// No description provided for @mealsSearchOrCreate.
  ///
  /// In en, this message translates to:
  /// **'Search or type a new meal name'**
  String get mealsSearchOrCreate;

  /// No description provided for @mealsLibraryFailed.
  ///
  /// In en, this message translates to:
  /// **'Your saved meals could not be loaded.'**
  String get mealsLibraryFailed;

  /// No description provided for @mealsCreateNamed.
  ///
  /// In en, this message translates to:
  /// **'Add “{name}”'**
  String mealsCreateNamed(String name);

  /// No description provided for @mealsWhenEaten.
  ///
  /// In en, this message translates to:
  /// **'When did you eat?'**
  String get mealsWhenEaten;

  /// No description provided for @mealsChangeTime.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get mealsChangeTime;

  /// No description provided for @mealsCarbsOptional.
  ///
  /// In en, this message translates to:
  /// **'Carbohydrates (optional)'**
  String get mealsCarbsOptional;

  /// No description provided for @mealsCarbsUnknownHint.
  ///
  /// In en, this message translates to:
  /// **'Leave empty if you do not know. It is never counted as zero.'**
  String get mealsCarbsUnknownHint;

  /// No description provided for @mealsCarbsRecordedHint.
  ///
  /// In en, this message translates to:
  /// **'From the recorded entry'**
  String get mealsCarbsRecordedHint;

  /// No description provided for @mealsCarbsEditedHint.
  ///
  /// In en, this message translates to:
  /// **'Entered by you (the recorded amount is kept separately)'**
  String get mealsCarbsEditedHint;

  /// No description provided for @mealsCarbsInvalid.
  ///
  /// In en, this message translates to:
  /// **'Enter an amount between 0 and 500 g, or leave it empty.'**
  String get mealsCarbsInvalid;

  /// No description provided for @mealsAlreadyLogged.
  ///
  /// In en, this message translates to:
  /// **'This entry already has a decision or a meal log.'**
  String get mealsAlreadyLogged;

  /// No description provided for @mealsSuggestionExpired.
  ///
  /// In en, this message translates to:
  /// **'This suggestion has expired. You can still log the meal manually.'**
  String get mealsSuggestionExpired;

  /// No description provided for @mealsTimeInvalid.
  ///
  /// In en, this message translates to:
  /// **'Check the meal time: it cannot be in the future or more than a year ago.'**
  String get mealsTimeInvalid;

  /// No description provided for @mealsPromptsSetting.
  ///
  /// In en, this message translates to:
  /// **'Meal suggestions and questions'**
  String get mealsPromptsSetting;

  /// No description provided for @mealsPromptsSettingNote.
  ///
  /// In en, this message translates to:
  /// **'Shown only on the Glucose screen while you use the app.'**
  String get mealsPromptsSettingNote;

  /// No description provided for @mealsHistoryFailed.
  ///
  /// In en, this message translates to:
  /// **'Your meal history could not be loaded.'**
  String get mealsHistoryFailed;

  /// No description provided for @mealsHistoryEmpty.
  ///
  /// In en, this message translates to:
  /// **'No meals logged in the last 30 days.'**
  String get mealsHistoryEmpty;

  /// No description provided for @mealsCarbsNotRecorded.
  ///
  /// In en, this message translates to:
  /// **'Carbohydrates not recorded'**
  String get mealsCarbsNotRecorded;

  /// No description provided for @mealsDetailTitle.
  ///
  /// In en, this message translates to:
  /// **'Meal'**
  String get mealsDetailTitle;

  /// No description provided for @mealsEditLog.
  ///
  /// In en, this message translates to:
  /// **'Edit carbohydrates'**
  String get mealsEditLog;

  /// No description provided for @mealsRenameMeal.
  ///
  /// In en, this message translates to:
  /// **'Rename meal'**
  String get mealsRenameMeal;

  /// No description provided for @mealsDeleteLog.
  ///
  /// In en, this message translates to:
  /// **'Remove this log'**
  String get mealsDeleteLog;

  /// No description provided for @mealsDeleteConfirm.
  ///
  /// In en, this message translates to:
  /// **'Remove this meal log? The saved meal and the recorded glucose data stay.'**
  String get mealsDeleteConfirm;

  /// No description provided for @mealsNameExists.
  ///
  /// In en, this message translates to:
  /// **'You already have a meal with this name.'**
  String get mealsNameExists;

  /// No description provided for @mealsLogNotFound.
  ///
  /// In en, this message translates to:
  /// **'This meal log no longer exists.'**
  String get mealsLogNotFound;

  /// No description provided for @mealsResponseFailed.
  ///
  /// In en, this message translates to:
  /// **'The glucose response could not be loaded.'**
  String get mealsResponseFailed;

  /// No description provided for @mealsEatenAt.
  ///
  /// In en, this message translates to:
  /// **'Eaten: {time}'**
  String mealsEatenAt(String time);

  /// No description provided for @mealsRecordedAt.
  ///
  /// In en, this message translates to:
  /// **'Carbohydrate entry recorded: {time}'**
  String mealsRecordedAt(String time);

  /// No description provided for @mealsCarbsRecorded.
  ///
  /// In en, this message translates to:
  /// **'{grams} carbohydrates (recorded)'**
  String mealsCarbsRecorded(String grams);

  /// No description provided for @mealsCarbsEntered.
  ///
  /// In en, this message translates to:
  /// **'{grams} carbohydrates (entered by you)'**
  String mealsCarbsEntered(String grams);

  /// No description provided for @mealsMeasurementAwaiting.
  ///
  /// In en, this message translates to:
  /// **'Waiting for glucose data after this meal.'**
  String get mealsMeasurementAwaiting;

  /// No description provided for @mealsMeasurementPartial.
  ///
  /// In en, this message translates to:
  /// **'Partly observed: the 4-hour window is not complete yet.'**
  String get mealsMeasurementPartial;

  /// No description provided for @mealsMeasurementAvailable.
  ///
  /// In en, this message translates to:
  /// **'Observed over the 4 hours after the meal.'**
  String get mealsMeasurementAvailable;

  /// No description provided for @mealsMeasurementInsufficient.
  ///
  /// In en, this message translates to:
  /// **'Not enough glucose data in the 4 hours after this meal.'**
  String get mealsMeasurementInsufficient;

  /// No description provided for @mealsSource.
  ///
  /// In en, this message translates to:
  /// **'Glucose from {source}'**
  String mealsSource(String source);

  /// No description provided for @mealsSourceImported.
  ///
  /// In en, this message translates to:
  /// **'Glucose from {source} (imported history, not live)'**
  String mealsSourceImported(String source);

  /// No description provided for @mealsOtherSourceNote.
  ///
  /// In en, this message translates to:
  /// **'Another source also has readings in this window. Sources are never combined.'**
  String get mealsOtherSourceNote;

  /// No description provided for @mealsSourceEvidenceChanged.
  ///
  /// In en, this message translates to:
  /// **'The recorded carbohydrate entry was changed or removed at its source. Your log is kept.'**
  String get mealsSourceEvidenceChanged;

  /// No description provided for @mealsChartLabel.
  ///
  /// In en, this message translates to:
  /// **'Glucose readings from 30 minutes before to 4 hours after the meal'**
  String get mealsChartLabel;

  /// No description provided for @mealsObservedTitle.
  ///
  /// In en, this message translates to:
  /// **'Observed glucose'**
  String get mealsObservedTitle;

  /// No description provided for @mealsBaseline.
  ///
  /// In en, this message translates to:
  /// **'Before the meal: {value} mg/dL at {time}'**
  String mealsBaseline(String value, String time);

  /// No description provided for @mealsNoBaseline.
  ///
  /// In en, this message translates to:
  /// **'No reading within 15 minutes before the meal.'**
  String get mealsNoBaseline;

  /// No description provided for @mealsHourLabel.
  ///
  /// In en, this message translates to:
  /// **'+{hour} h'**
  String mealsHourLabel(int hour);

  /// No description provided for @mealsMilestoneValue.
  ///
  /// In en, this message translates to:
  /// **'{value} mg/dL ({delta}) at {time}'**
  String mealsMilestoneValue(String value, String delta, String time);

  /// No description provided for @mealsMilestoneComparable.
  ///
  /// In en, this message translates to:
  /// **'Comparable'**
  String get mealsMilestoneComparable;

  /// No description provided for @mealsMilestonePending.
  ///
  /// In en, this message translates to:
  /// **'Pending'**
  String get mealsMilestonePending;

  /// No description provided for @mealsMilestoneMissing.
  ///
  /// In en, this message translates to:
  /// **'No reading near this time'**
  String get mealsMilestoneMissing;

  /// No description provided for @mealsMilestoneNoBaseline.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: no pre-meal reading'**
  String get mealsMilestoneNoBaseline;

  /// No description provided for @mealsMilestoneLowCoverage.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: too little data'**
  String get mealsMilestoneLowCoverage;

  /// No description provided for @mealsMilestonePrior.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: earlier intake within 4 hours'**
  String get mealsMilestonePrior;

  /// No description provided for @mealsMilestoneOverlap.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: after another intake'**
  String get mealsMilestoneOverlap;

  /// No description provided for @mealsMilestoneFactor.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: another factor reported'**
  String get mealsMilestoneFactor;

  /// No description provided for @mealsMilestoneUnknown.
  ///
  /// In en, this message translates to:
  /// **'Shown, not compared: context unclear'**
  String get mealsMilestoneUnknown;

  /// No description provided for @mealsUsablePeak.
  ///
  /// In en, this message translates to:
  /// **'Before the next intake ({minutes} min): observed peak {value} mg/dL'**
  String mealsUsablePeak(int minutes, String value);

  /// No description provided for @mealsFullPeakOverlapping.
  ///
  /// In en, this message translates to:
  /// **'Whole observed window: peak {value} mg/dL (includes time after another intake)'**
  String mealsFullPeakOverlapping(String value);

  /// No description provided for @mealsFullPeak.
  ///
  /// In en, this message translates to:
  /// **'Observed peak {value} mg/dL over {minutes} min'**
  String mealsFullPeak(String value, int minutes);

  /// No description provided for @mealsInsulinTitle.
  ///
  /// In en, this message translates to:
  /// **'Recorded insulin (context)'**
  String get mealsInsulinTitle;

  /// No description provided for @mealsInsulinRow.
  ///
  /// In en, this message translates to:
  /// **'{source}: {linked, plural, =0{no meal bolus} =1{1 meal bolus} other{{linked} meal boluses}} ({linkedUnits} U); {other, plural, =0{no other bolus} =1{1 other bolus} other{{other} other boluses}} ({otherUnits} U) in the window'**
  String mealsInsulinRow(
    String source,
    int linked,
    String linkedUnits,
    int other,
    String otherUnits,
  );

  /// No description provided for @mealsInsulinNote.
  ///
  /// In en, this message translates to:
  /// **'Delivered bolus records only, per source. Basal insulin is not included, so this is not a total dose.'**
  String get mealsInsulinNote;

  /// No description provided for @mealsAddContext.
  ///
  /// In en, this message translates to:
  /// **'Add context'**
  String get mealsAddContext;

  /// No description provided for @mealsChangeContext.
  ///
  /// In en, this message translates to:
  /// **'Change context'**
  String get mealsChangeContext;

  /// No description provided for @mealsSafetyNote.
  ///
  /// In en, this message translates to:
  /// **'For information only. This is not medical advice and does not replace your CGM or pump alerts. You can discuss recurring observations and your recorded carbohydrate and insulin timing with your care team.'**
  String get mealsSafetyNote;

  /// No description provided for @mealsContextUnknownTime.
  ///
  /// In en, this message translates to:
  /// **'You reported additional food at an unknown time, so values are described but not compared.'**
  String get mealsContextUnknownTime;

  /// No description provided for @mealsContextPriorMeal.
  ///
  /// In en, this message translates to:
  /// **'Another meal or snack was recorded within 4 hours before this meal.'**
  String get mealsContextPriorMeal;

  /// No description provided for @mealsContextOverlap.
  ///
  /// In en, this message translates to:
  /// **'Another meal or snack was recorded during this window; later values are shown but not compared.'**
  String get mealsContextOverlap;

  /// No description provided for @mealsContextUnknown.
  ///
  /// In en, this message translates to:
  /// **'Other carbohydrate entries or an unclear answer are recorded around this meal, so some values are not compared.'**
  String get mealsContextUnknown;

  /// No description provided for @mealsContextFactors.
  ///
  /// In en, this message translates to:
  /// **'You reported another factor during this window.'**
  String get mealsContextFactors;

  /// No description provided for @mealsContextNoFood.
  ///
  /// In en, this message translates to:
  /// **'You reported no additional food. Other factors may still have contributed.'**
  String get mealsContextNoFood;

  /// No description provided for @mealsContextUnverified.
  ///
  /// In en, this message translates to:
  /// **'No other intake is recorded, but this has not been confirmed.'**
  String get mealsContextUnverified;

  /// No description provided for @mealsInsightRecorded.
  ///
  /// In en, this message translates to:
  /// **'You recorded {meal}.'**
  String mealsInsightRecorded(String meal);

  /// No description provided for @mealsInsightRecordedCarbs.
  ///
  /// In en, this message translates to:
  /// **'You recorded {meal} with {grams} carbohydrates.'**
  String mealsInsightRecordedCarbs(String meal, String grams);

  /// No description provided for @mealsInsightPeak.
  ///
  /// In en, this message translates to:
  /// **'Glucose went from {baseline} to an observed peak of {peak} mg/dL during the monitored {minutes} minutes.'**
  String mealsInsightPeak(String baseline, String peak, int minutes);

  /// No description provided for @mealsInsightPeakBeforeNext.
  ///
  /// In en, this message translates to:
  /// **'Glucose went from {baseline} to an observed peak of {peak} mg/dL in the {minutes} minutes before the next recorded intake.'**
  String mealsInsightPeakBeforeNext(String baseline, String peak, int minutes);

  /// No description provided for @mealsInsightMealBolus.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{A delivered meal bolus of {units} U was recorded by {source}.} other{{count} delivered meal boluses ({units} U together) were recorded by {source}.}}'**
  String mealsInsightMealBolus(int count, String units, String source);

  /// No description provided for @mealsInsightNoFood.
  ///
  /// In en, this message translates to:
  /// **'You reported no additional food. Other factors may still have contributed.'**
  String get mealsInsightNoFood;

  /// No description provided for @mealsComparisonTitle.
  ///
  /// In en, this message translates to:
  /// **'Compared with similar occasions'**
  String get mealsComparisonTitle;

  /// No description provided for @mealsComparisonSimilarCarbs.
  ///
  /// In en, this message translates to:
  /// **'Same meal with {from}–{to} g recorded carbohydrates: {count, plural, =1{1 occasion} other{{count} occasions}} found in the last 180 days (up to the 500 most recent logs of this meal are searched, so older occasions may be left out). Similar amounts do not prove similar portions.'**
  String mealsComparisonSimilarCarbs(String from, String to, int count);

  /// No description provided for @mealsComparisonUnknownCarbs.
  ///
  /// In en, this message translates to:
  /// **'Same meal without recorded carbohydrates: {count, plural, =1{1 occasion} other{{count} occasions}} found in the last 180 days (up to the 500 most recent logs of this meal are searched, so older occasions may be left out).'**
  String mealsComparisonUnknownCarbs(int count);

  /// No description provided for @mealsComparisonInsufficient.
  ///
  /// In en, this message translates to:
  /// **'Not enough comparable occasions yet (at least 2 are needed).'**
  String get mealsComparisonInsufficient;

  /// No description provided for @mealsComparisonOutsideHorizon.
  ///
  /// In en, this message translates to:
  /// **'This occasion is more than 180 days old, so it is not compared with other occasions. Its own response is still shown.'**
  String get mealsComparisonOutsideHorizon;

  /// No description provided for @mealsComparisonHour.
  ///
  /// In en, this message translates to:
  /// **'+{hour} h: average {mean} mg/dL from {n} comparable occasions ({excluded} not compared)'**
  String mealsComparisonHour(int hour, String mean, int n, int excluded);

  /// No description provided for @mealsComparisonHourFew.
  ///
  /// In en, this message translates to:
  /// **'+{hour} h: {n} comparable (too few for an average)'**
  String mealsComparisonHourFew(int hour, int n);

  /// No description provided for @mealsComparisonFailed.
  ///
  /// In en, this message translates to:
  /// **'The comparison could not be loaded.'**
  String get mealsComparisonFailed;

  /// No description provided for @mealsComparisonNote.
  ///
  /// In en, this message translates to:
  /// **'Occasions after another intake or with other reported factors are kept but not compared.'**
  String get mealsComparisonNote;

  /// No description provided for @mealsRecurringHigh.
  ///
  /// In en, this message translates to:
  /// **'A sustained high was observed in {affected} of {eligible} comparable recorded occasions, each observed for {hours} hours after the meal.'**
  String mealsRecurringHigh(int affected, int eligible, int hours);

  /// No description provided for @mealsRecurringLow.
  ///
  /// In en, this message translates to:
  /// **'A sustained low was observed in {affected} of {eligible} comparable recorded occasions, each observed for {hours} hours after the meal.'**
  String mealsRecurringLow(int affected, int eligible, int hours);

  /// No description provided for @mealsRecurringNoFood.
  ///
  /// In en, this message translates to:
  /// **'No additional intake was reported for these occasions.'**
  String get mealsRecurringNoFood;

  /// No description provided for @mealsNotRecurringHigh.
  ///
  /// In en, this message translates to:
  /// **'No repeated sustained high among {eligible} comparable occasions observed for {hours} hours. This does not mean the meal is safe or unsafe.'**
  String mealsNotRecurringHigh(int eligible, int hours);

  /// No description provided for @mealsNotRecurringLow.
  ///
  /// In en, this message translates to:
  /// **'No repeated sustained low among {eligible} comparable occasions observed for {hours} hours. This does not mean the meal is safe or unsafe.'**
  String mealsNotRecurringLow(int eligible, int hours);

  /// No description provided for @mealsRecurrenceInsufficient.
  ///
  /// In en, this message translates to:
  /// **'Not enough comparable occasions yet to look for a repeated pattern (at least 3 are needed).'**
  String get mealsRecurrenceInsufficient;

  /// No description provided for @mealsRecurrenceNotCounted.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 other occasion was not counted} other{{count} other occasions were not counted}} (another intake, a reported factor, unclear context or incomplete data).'**
  String mealsRecurrenceNotCounted(int count);

  /// No description provided for @glucoseTabOverview.
  ///
  /// In en, this message translates to:
  /// **'Overview'**
  String get glucoseTabOverview;

  /// No description provided for @glucoseTabTrends.
  ///
  /// In en, this message translates to:
  /// **'Trends'**
  String get glucoseTabTrends;

  /// No description provided for @glucoseTabMeals.
  ///
  /// In en, this message translates to:
  /// **'Meals'**
  String get glucoseTabMeals;

  /// No description provided for @glucoseDataSourcesTitle.
  ///
  /// In en, this message translates to:
  /// **'Data sources'**
  String get glucoseDataSourcesTitle;

  /// No description provided for @glucoseDataSourcesManage.
  ///
  /// In en, this message translates to:
  /// **'Manage data sources'**
  String get glucoseDataSourcesManage;

  /// No description provided for @glucoseDataSourcesNightscoutOff.
  ///
  /// In en, this message translates to:
  /// **'Connecting Nightscout is not available on this server. You can still import a CareLink CSV file.'**
  String get glucoseDataSourcesNightscoutOff;

  /// No description provided for @glucoseOverviewNightscoutStatus.
  ///
  /// In en, this message translates to:
  /// **'Nightscout: {state}'**
  String glucoseOverviewNightscoutStatus(String state);

  /// No description provided for @glucoseOverviewNightscoutUnknown.
  ///
  /// In en, this message translates to:
  /// **'The Nightscout status could not be checked right now.'**
  String get glucoseOverviewNightscoutUnknown;

  /// No description provided for @glucoseOverviewNotLive.
  ///
  /// In en, this message translates to:
  /// **'RepoCare shows stored readings. Nightscout is copied periodically, and imported CSV files never update by themselves; nothing here is a real-time alarm.'**
  String get glucoseOverviewNotLive;

  /// No description provided for @glucoseOverviewNoDataTitle.
  ///
  /// In en, this message translates to:
  /// **'No glucose data yet'**
  String get glucoseOverviewNoDataTitle;

  /// No description provided for @glucoseOverviewNoDataBody.
  ///
  /// In en, this message translates to:
  /// **'Import a CareLink CSV export or connect a Nightscout site to see your glucose history here.'**
  String get glucoseOverviewNoDataBody;

  /// No description provided for @glucoseOverviewImportCsv.
  ///
  /// In en, this message translates to:
  /// **'Import CareLink CSV'**
  String get glucoseOverviewImportCsv;

  /// No description provided for @glucoseOverviewConnectNightscout.
  ///
  /// In en, this message translates to:
  /// **'Connect Nightscout'**
  String get glucoseOverviewConnectNightscout;

  /// No description provided for @glucoseOverviewLatestTitle.
  ///
  /// In en, this message translates to:
  /// **'Latest recorded value'**
  String get glucoseOverviewLatestTitle;

  /// No description provided for @glucoseOverviewLatestMeasured.
  ///
  /// In en, this message translates to:
  /// **'Measured {time}'**
  String glucoseOverviewLatestMeasured(String time);

  /// No description provided for @glucoseOverviewLatestSource.
  ///
  /// In en, this message translates to:
  /// **'Source: {source}'**
  String glucoseOverviewLatestSource(String source);

  /// No description provided for @glucoseOverviewLatestStored.
  ///
  /// In en, this message translates to:
  /// **'This is the newest stored reading, not a live value.'**
  String get glucoseOverviewLatestStored;

  /// No description provided for @glucoseOverviewMealsTitle.
  ///
  /// In en, this message translates to:
  /// **'From your meals'**
  String get glucoseOverviewMealsTitle;

  /// No description provided for @glucoseOverviewOpenMeals.
  ///
  /// In en, this message translates to:
  /// **'Open Meals'**
  String get glucoseOverviewOpenMeals;

  /// No description provided for @glucoseHighlightsTitle.
  ///
  /// In en, this message translates to:
  /// **'Highlights'**
  String get glucoseHighlightsTitle;

  /// No description provided for @glucoseHighlightsEmpty.
  ///
  /// In en, this message translates to:
  /// **'No highlights yet. A highlight appears only when the stored data supports it.'**
  String get glucoseHighlightsEmpty;

  /// No description provided for @glucoseHighlightChangeTitle.
  ///
  /// In en, this message translates to:
  /// **'Last {days} days compared with the {days} days before'**
  String glucoseHighlightChangeTitle(int days);

  /// No description provided for @glucoseHighlightPeriods.
  ///
  /// In en, this message translates to:
  /// **'A: {a} · B: {b}'**
  String glucoseHighlightPeriods(String a, String b);

  /// No description provided for @glucoseHighlightLimited.
  ///
  /// In en, this message translates to:
  /// **'Limited comparison: see the details.'**
  String get glucoseHighlightLimited;

  /// No description provided for @glucoseHighlightPatternTitle.
  ///
  /// In en, this message translates to:
  /// **'Recurring time-of-day pattern'**
  String get glucoseHighlightPatternTitle;

  /// No description provided for @glucoseHighlightPatternPeriod.
  ///
  /// In en, this message translates to:
  /// **'In {period}'**
  String glucoseHighlightPatternPeriod(String period);

  /// No description provided for @glucoseHighlightDetails.
  ///
  /// In en, this message translates to:
  /// **'Details'**
  String get glucoseHighlightDetails;

  /// No description provided for @glucoseTrendsNoData.
  ///
  /// In en, this message translates to:
  /// **'Trends appear after you import a CareLink CSV file or connect Nightscout.'**
  String get glucoseTrendsNoData;

  /// No description provided for @glucoseMealsUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Meal logging is not enabled on this server.'**
  String get glucoseMealsUnavailable;

  /// No description provided for @glucoseMealsRecentTitle.
  ///
  /// In en, this message translates to:
  /// **'Recent meals'**
  String get glucoseMealsRecentTitle;

  /// No description provided for @glucoseMealsAllAndSettings.
  ///
  /// In en, this message translates to:
  /// **'All meals and prompt settings'**
  String get glucoseMealsAllAndSettings;

  /// No description provided for @glucoseCompareTitle.
  ///
  /// In en, this message translates to:
  /// **'Compare periods'**
  String get glucoseCompareTitle;

  /// No description provided for @glucoseCompareActionBody.
  ///
  /// In en, this message translates to:
  /// **'Compare two equal periods of 7, 14 or 30 days from the same source.'**
  String get glucoseCompareActionBody;

  /// No description provided for @glucoseCompareLength.
  ///
  /// In en, this message translates to:
  /// **'Length'**
  String get glucoseCompareLength;

  /// No description provided for @glucoseComparePeriods.
  ///
  /// In en, this message translates to:
  /// **'Periods'**
  String get glucoseComparePeriods;

  /// No description provided for @glucoseCompareModeAutomatic.
  ///
  /// In en, this message translates to:
  /// **'Latest vs previous'**
  String get glucoseCompareModeAutomatic;

  /// No description provided for @glucoseCompareModeCustom.
  ///
  /// In en, this message translates to:
  /// **'Choose dates'**
  String get glucoseCompareModeCustom;

  /// No description provided for @glucoseCompareSource.
  ///
  /// In en, this message translates to:
  /// **'Source'**
  String get glucoseCompareSource;

  /// No description provided for @glucoseCompareSourceNumbered.
  ///
  /// In en, this message translates to:
  /// **'{source} {number}'**
  String glucoseCompareSourceNumbered(String source, int number);

  /// No description provided for @glucoseComparePeriodAStart.
  ///
  /// In en, this message translates to:
  /// **'Period A (selected) starts'**
  String get glucoseComparePeriodAStart;

  /// No description provided for @glucoseComparePeriodBStart.
  ///
  /// In en, this message translates to:
  /// **'Period B (reference) starts'**
  String get glucoseComparePeriodBStart;

  /// No description provided for @glucoseComparePickDate.
  ///
  /// In en, this message translates to:
  /// **'Choose a date'**
  String get glucoseComparePickDate;

  /// No description provided for @glucoseCompareProblemMissing.
  ///
  /// In en, this message translates to:
  /// **'Choose a start date for both periods.'**
  String get glucoseCompareProblemMissing;

  /// No description provided for @glucoseCompareProblemAFuture.
  ///
  /// In en, this message translates to:
  /// **'Period A would end after today. Choose an earlier start.'**
  String get glucoseCompareProblemAFuture;

  /// No description provided for @glucoseCompareProblemBFuture.
  ///
  /// In en, this message translates to:
  /// **'Period B would end after today. Choose an earlier start.'**
  String get glucoseCompareProblemBFuture;

  /// No description provided for @glucoseCompareProblemOverlap.
  ///
  /// In en, this message translates to:
  /// **'The two periods share days. Choose periods that do not overlap.'**
  String get glucoseCompareProblemOverlap;

  /// No description provided for @glucoseCompareErrorFuture.
  ///
  /// In en, this message translates to:
  /// **'A period would end after today in the selected time zone. Choose an earlier start.'**
  String get glucoseCompareErrorFuture;

  /// No description provided for @glucoseCompareErrorTooOld.
  ///
  /// In en, this message translates to:
  /// **'Periods can start at most 3 years ago.'**
  String get glucoseCompareErrorTooOld;

  /// No description provided for @glucoseCompareNotAvailable.
  ///
  /// In en, this message translates to:
  /// **'Comparing periods is not available on this server.'**
  String get glucoseCompareNotAvailable;

  /// No description provided for @glucoseCompareFailed.
  ///
  /// In en, this message translates to:
  /// **'The comparison could not be loaded.'**
  String get glucoseCompareFailed;

  /// No description provided for @glucoseCompareNoValue.
  ///
  /// In en, this message translates to:
  /// **'not available'**
  String get glucoseCompareNoValue;

  /// No description provided for @glucoseCompareShortA.
  ///
  /// In en, this message translates to:
  /// **'A'**
  String get glucoseCompareShortA;

  /// No description provided for @glucoseCompareShortB.
  ///
  /// In en, this message translates to:
  /// **'B'**
  String get glucoseCompareShortB;

  /// No description provided for @glucoseCompareShortBoth.
  ///
  /// In en, this message translates to:
  /// **'both periods'**
  String get glucoseCompareShortBoth;

  /// No description provided for @glucoseCompareLabelA.
  ///
  /// In en, this message translates to:
  /// **'A (selected): {range}'**
  String glucoseCompareLabelA(String range);

  /// No description provided for @glucoseCompareLabelB.
  ///
  /// In en, this message translates to:
  /// **'B (reference): {range}'**
  String glucoseCompareLabelB(String range);

  /// No description provided for @glucoseCompareObserved.
  ///
  /// In en, this message translates to:
  /// **'Observed {observed} of {days} days · readings cover {coverage} of the observed time ({requested} of the whole period)'**
  String glucoseCompareObserved(
    String observed,
    int days,
    String coverage,
    String requested,
  );

  /// No description provided for @glucoseCompareDaysNotObserved.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 day not observed yet} other{{count} days not observed}}'**
  String glucoseCompareDaysNotObserved(int count);

  /// No description provided for @glucoseCompareDaysWithoutReadings.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 observed day has no readings} other{{count} observed days have no readings}}'**
  String glucoseCompareDaysWithoutReadings(int count);

  /// No description provided for @glucoseCompareDirection.
  ///
  /// In en, this message translates to:
  /// **'Changes are A minus B.'**
  String get glucoseCompareDirection;

  /// No description provided for @glucoseCompareImported.
  ///
  /// In en, this message translates to:
  /// **'Imported history: not live.'**
  String get glucoseCompareImported;

  /// No description provided for @glucoseCompareBestSource.
  ///
  /// In en, this message translates to:
  /// **'Chosen because it has the most complete data in both periods. Sources are never combined.'**
  String get glucoseCompareBestSource;

  /// No description provided for @glucoseCompareOtherSources.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 other source has data in these periods; it is not combined.} other{{count} other sources have data in these periods; they are not combined.}}'**
  String glucoseCompareOtherSources(int count);

  /// No description provided for @glucoseCompareNoCommonTitle.
  ///
  /// In en, this message translates to:
  /// **'No comparable data'**
  String get glucoseCompareNoCommonTitle;

  /// No description provided for @glucoseCompareNoCommonAuto.
  ///
  /// In en, this message translates to:
  /// **'No single source has readings in both periods. Sources are never combined. Choose other dates or another source.'**
  String get glucoseCompareNoCommonAuto;

  /// No description provided for @glucoseCompareNoCommonRequested.
  ///
  /// In en, this message translates to:
  /// **'The selected source has no readings in at least one period. Another source is never used instead.'**
  String get glucoseCompareNoCommonRequested;

  /// No description provided for @glucoseCompareCandidate.
  ///
  /// In en, this message translates to:
  /// **'{source}: {a} readings in A, {b} in B'**
  String glucoseCompareCandidate(String source, int a, int b);

  /// No description provided for @glucoseCompareSummaryTitle.
  ///
  /// In en, this message translates to:
  /// **'What changed'**
  String get glucoseCompareSummaryTitle;

  /// No description provided for @glucoseCompareDetailsTitle.
  ///
  /// In en, this message translates to:
  /// **'Details'**
  String get glucoseCompareDetailsTitle;

  /// No description provided for @glucoseCompareBelowRange.
  ///
  /// In en, this message translates to:
  /// **'Below range (under 70 mg/dL)'**
  String get glucoseCompareBelowRange;

  /// No description provided for @glucoseCompareAboveRange.
  ///
  /// In en, this message translates to:
  /// **'Above range (over 180 mg/dL)'**
  String get glucoseCompareAboveRange;

  /// No description provided for @glucoseCompareCoverage.
  ///
  /// In en, this message translates to:
  /// **'Coverage of the observed time'**
  String get glucoseCompareCoverage;

  /// No description provided for @glucoseCompareGmiWithheld.
  ///
  /// In en, this message translates to:
  /// **'GMI is compared only when both periods have at least 14 days and 70% coverage.'**
  String get glucoseCompareGmiWithheld;

  /// No description provided for @glucoseComparePp.
  ///
  /// In en, this message translates to:
  /// **'{value} pp'**
  String glucoseComparePp(String value);

  /// No description provided for @glucoseCompareRowValues.
  ///
  /// In en, this message translates to:
  /// **'A {a} · B {b} · change {change}'**
  String glucoseCompareRowValues(String a, String b, String change);

  /// No description provided for @glucoseCompareRowValuesNoChange.
  ///
  /// In en, this message translates to:
  /// **'A {a} · B {b}'**
  String glucoseCompareRowValuesNoChange(String a, String b);

  /// No description provided for @glucoseCompareTirTitle.
  ///
  /// In en, this message translates to:
  /// **'Time in range (70–180 mg/dL)'**
  String get glucoseCompareTirTitle;

  /// No description provided for @glucoseCompareTirChange.
  ///
  /// In en, this message translates to:
  /// **'Change: {change} percentage points'**
  String glucoseCompareTirChange(String change);

  /// No description provided for @glucoseCompareTirSemantics.
  ///
  /// In en, this message translates to:
  /// **'Time in range: A {a}, B {b}, change {change} percentage points'**
  String glucoseCompareTirSemantics(String a, String b, String change);

  /// No description provided for @glucoseCompareNoteTirRose.
  ///
  /// In en, this message translates to:
  /// **'Time in range rose from {from} to {to} ({change} percentage points).'**
  String glucoseCompareNoteTirRose(String from, String to, String change);

  /// No description provided for @glucoseCompareNoteTirFell.
  ///
  /// In en, this message translates to:
  /// **'Time in range fell from {from} to {to} ({change} percentage points).'**
  String glucoseCompareNoteTirFell(String from, String to, String change);

  /// No description provided for @glucoseCompareNoteTirSimilar.
  ///
  /// In en, this message translates to:
  /// **'Time in range was similar: {a} in A and {b} in B ({change} percentage points).'**
  String glucoseCompareNoteTirSimilar(String a, String b, String change);

  /// No description provided for @glucoseCompareNoteTbrRose.
  ///
  /// In en, this message translates to:
  /// **'Time below range increased from {from} to {to}.'**
  String glucoseCompareNoteTbrRose(String from, String to);

  /// No description provided for @glucoseCompareNoteTbrFell.
  ///
  /// In en, this message translates to:
  /// **'Time below range decreased from {from} to {to}.'**
  String glucoseCompareNoteTbrFell(String from, String to);

  /// No description provided for @glucoseCompareNoteVeryLowRose.
  ///
  /// In en, this message translates to:
  /// **'Time below 54 mg/dL increased from {from} to {to}.'**
  String glucoseCompareNoteVeryLowRose(String from, String to);

  /// No description provided for @glucoseCompareLimitationsTitle.
  ///
  /// In en, this message translates to:
  /// **'Limitations'**
  String get glucoseCompareLimitationsTitle;

  /// No description provided for @glucoseCompareLimitNotRepresentativeBoth.
  ///
  /// In en, this message translates to:
  /// **'Neither period meets the 14-day, 70% coverage guideline, so the numbers describe the recorded days only.'**
  String get glucoseCompareLimitNotRepresentativeBoth;

  /// No description provided for @glucoseCompareLimitNotRepresentative.
  ///
  /// In en, this message translates to:
  /// **'Period {period} does not meet the 14-day, 70% coverage guideline; its numbers describe the recorded days only.'**
  String glucoseCompareLimitNotRepresentative(String period);

  /// No description provided for @glucoseCompareLimitLowCoverage.
  ///
  /// In en, this message translates to:
  /// **'Period {period} has readings for only {coverage} of its observed time.'**
  String glucoseCompareLimitLowCoverage(String period, String coverage);

  /// No description provided for @glucoseCompareLimitFewerDays.
  ///
  /// In en, this message translates to:
  /// **'Comparison is limited because fewer days were observed in period {period} ({a} days in A, {b} in B).'**
  String glucoseCompareLimitFewerDays(String period, String a, String b);

  /// No description provided for @glucoseCompareLimitCoverageDiffers.
  ///
  /// In en, this message translates to:
  /// **'Coverage differs between the periods ({a} in A, {b} in B).'**
  String glucoseCompareLimitCoverageDiffers(String a, String b);

  /// No description provided for @glucoseCompareLimitPartial.
  ///
  /// In en, this message translates to:
  /// **'Period {period} is not fully observed: it ends today or after the stored data ends.'**
  String glucoseCompareLimitPartial(String period);

  /// No description provided for @glucoseCompareLimitIrregular.
  ///
  /// In en, this message translates to:
  /// **'Readings in period {period} arrive at irregular intervals.'**
  String glucoseCompareLimitIrregular(String period);

  /// No description provided for @glucoseComparePatternsTitle.
  ///
  /// In en, this message translates to:
  /// **'Recurring time-of-day patterns'**
  String get glucoseComparePatternsTitle;

  /// No description provided for @glucoseComparePatternsNone.
  ///
  /// In en, this message translates to:
  /// **'No recurring pattern was detected in either period.'**
  String get glucoseComparePatternsNone;

  /// No description provided for @glucoseComparePatternLow.
  ///
  /// In en, this message translates to:
  /// **'Lows below {threshold} mg/dL starting {start}–{end}'**
  String glucoseComparePatternLow(String threshold, String start, String end);

  /// No description provided for @glucoseComparePatternHigh.
  ///
  /// In en, this message translates to:
  /// **'Highs above {threshold} mg/dL starting {start}–{end}'**
  String glucoseComparePatternHigh(String threshold, String start, String end);

  /// No description provided for @glucoseComparePatternDetected.
  ///
  /// In en, this message translates to:
  /// **'{period}: on {affected} of {eligible} eligible days'**
  String glucoseComparePatternDetected(
    String period,
    int affected,
    int eligible,
  );

  /// No description provided for @glucoseComparePatternNotDetected.
  ///
  /// In en, this message translates to:
  /// **'{period}: not recurring ({eligible} eligible days)'**
  String glucoseComparePatternNotDetected(String period, int eligible);

  /// No description provided for @glucoseComparePatternInsufficient.
  ///
  /// In en, this message translates to:
  /// **'{period}: not enough data to tell ({eligible} eligible days)'**
  String glucoseComparePatternInsufficient(String period, int eligible);

  /// No description provided for @glucoseCompareDisclaimer.
  ///
  /// In en, this message translates to:
  /// **'This describes recorded readings only. It is not a health score, a diagnosis or treatment advice, and a lower average alone does not mean better control.'**
  String get glucoseCompareDisclaimer;

  /// No description provided for @glucoseAnalyticsDailyTirTitle.
  ///
  /// In en, this message translates to:
  /// **'Time in range per day'**
  String get glucoseAnalyticsDailyTirTitle;

  /// No description provided for @glucoseAnalyticsDailyTirNote.
  ///
  /// In en, this message translates to:
  /// **'{start} to {end}. A short grey mark is a day without readings, not 0%.'**
  String glucoseAnalyticsDailyTirNote(String start, String end);

  /// No description provided for @glucoseAnalyticsDailyTirSemantics.
  ///
  /// In en, this message translates to:
  /// **'Daily time in range from {start} to {end}; {missing} days without readings'**
  String glucoseAnalyticsDailyTirSemantics(
    String start,
    String end,
    int missing,
  );

  /// No description provided for @dashboardDailyAverage.
  ///
  /// In en, this message translates to:
  /// **'Daily average'**
  String get dashboardDailyAverage;

  /// No description provided for @dashboardSleepEnded.
  ///
  /// In en, this message translates to:
  /// **'Ended {time}'**
  String dashboardSleepEnded(String time);

  /// No description provided for @dashboardSleepDuration.
  ///
  /// In en, this message translates to:
  /// **'Sleep duration'**
  String get dashboardSleepDuration;

  /// No description provided for @dashboardNoRecentReadings.
  ///
  /// In en, this message translates to:
  /// **'No recent readings yet'**
  String get dashboardNoRecentReadings;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['ar', 'en'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'ar':
      return AppLocalizationsAr();
    case 'en':
      return AppLocalizationsEn();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
