package com.repocare.backend.ai.chat;

import java.util.regex.Pattern;

/**
 * Deterministic detection of a first-person symptom question (English, Arabic MSA and Saudi/Gulf dialect), for example
 * "I feel dizzy when I stand up", "عندي صداع من يومين وش ممكن يكون؟", "رجلي تنمل". It runs after the urgent check, which
 * still answers urgent symptoms first. A match only changes how the answer is generated and checked: cautious everyday
 * education and see-a-doctor signs, never a condition or medicine ({@link PersonalClaimSafetyPolicy.AnswerKind#SYMPTOM}).
 * General questions about a symptom ("What causes dizziness?") are not first person and stay general education.
 */
public final class SymptomQuestionDetector {

    // Runs on EmergencySignalDetector.normalize() output.
    private static final String B = "(?<![\\p{L}\\p{N}])";
    private static final String E = "(?![\\p{L}\\p{N}])";

    private static final Pattern FIRST_PERSON_EN = Pattern.compile("\\b(?:i|i m|im|i ve|ive|me|my|myself)\\b");
    private static final Pattern SYMPTOM_EN = Pattern.compile("\\b(?:dizz\\w*|light ?headed\\w*|headaches?|migraines?"
            + "|tired|tiredness|fatigue\\w*|exhausted|exhaustion|weak|weakness|nause\\w*|vomit\\w*|throwing up|pains?"
            + "|painful|aches?|aching|achy|hurts?|hurting|sore|soreness|cough\\w*|fever\\w*|chills|numb\\w*|tingl\\w*"
            + "|pins and needles|cramp\\w*|itch\\w*|rash\\w*|swell\\w*|swollen|palpitations?|racing heart|heart (?:is )?racing"
            + "|pounding heart|insomnia|can t sleep|cannot sleep|trouble sleeping|sleepless|bloat\\w*|constipat\\w*"
            + "|diarrh\\w*|heartburn|reflux|blurr\\w*|ringing in my ears|tinnitus|sweating|night sweats|shak\\w*|tremor\\w*"
            + "|hair loss|losing hair|thirst\\w*|peeing|urinat\\w*|out of breath|stiff\\w*|burning|cold hands|cold feet"
            + "|bruis\\w*|runny nose|sneez\\w*|stuffy|congest\\w*|stomach ?ache|anxious|stressed|low mood|feel(?:ing)? (?:off"
            + "|unwell|sick|ill|bad|awful|terrible|faint))\\b");

    private static final Pattern FIRST_PERSON_AR = Pattern.compile(B + "[وف]?(?:عندي|لدي|اعاني|اشعر|احس|حاس|حاسه"
            + "|حسيت|صار ?لي|يجيني|تجيني|جاني|جتني|اصابني|معي|فيني|صاير|صايره|انا)" + E
            + "|" + B + "[وف]?(?:راسي|بطني|ظهري|رجلي|رجليني|رجولي|ايدي|يدي|يديني|كتفي|رقبتي|ركبتي|عيني|عيوني|اذني|حلقي"
                    + "|معدتي|جسمي|اسناني|ضرسي|قلبي|صدري|مفاصلي|عضلاتي|اصابعي|وجهي|جلدي|نومي)" + E
            + "|" + B + "(?:ادوخ|اتعب|اسعل|اكح|ارجف|اعرق|استفرغ|ارجع|احك)" + E
            + "|" + B + "(?:ي|ت)(?:عور|وجع|الم|تعب|حك|حرق|ضايق|نمل)ني" + E);
    private static final Pattern SYMPTOM_AR = Pattern.compile(B + "[وفب]?(?:ال)?(?:صداع|دوخه|دوخان|دوار|دايخ|دايخه|تعب"
            + "|تعبان|تعبانه|ارهاق|مرهق|مرهقه|خمول|غثيان|لوعه|ترجيع|استفراغ|الم|وجع|اوجاع|يعور|يوجع|تعور|توجع|كحه|سعال"
            + "|حراره|حمي|سخونه|تنميل|تنمل|ينمل|يتنمل|خدر|مخدر|منمل|رجفه|رعشه|حكه|طفح|تورم|انتفاخ|خفقان|نغزه|نغزات|حرقه"
            + "|حموضه|امساك|اسهال|ارق|زغلله|طنين|تساقط|عطش|تبول|قلق|توتر|زكام|رشح|عطاس|تيبس|ضعف|ادوخ|اتعب)" + E
            + "|" + B + "(?:ي|ت)(?:عور|وجع|الم|تعب|حك|حرق|نمل)ني" + E);

    public boolean detect(String question) {
        String text = EmergencySignalDetector.normalize(question);
        if (text.isEmpty()) return false;
        // A question naming a lab marker is about the user's results ("Is my hemoglobin weak?", "عندي ضعف في
        // الهيموغلوبين؟"), never a symptom question; the personal-answer rules apply to it.
        var marker = ChatBiomarkerLexicon.match(question);
        if (!marker.codes().isEmpty() || marker.ambiguous()) return false;
        return FIRST_PERSON_EN.matcher(text).find() && SYMPTOM_EN.matcher(text).find()
                || FIRST_PERSON_AR.matcher(text).find() && SYMPTOM_AR.matcher(text).find();
    }
}
