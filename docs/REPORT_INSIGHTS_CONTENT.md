# Report Insights V1 — Content, all panels

**Status:** Verified against published sources on 2026-10-16 (all 31 open questions resolved; see the ✅ notes). The medical student was not available. A clinician review is still welcome before release, but is no longer blocking.
**Regional focus:** Saudi Arabia and the Gulf (thalassemia and sickle cell trait, benign neutropenia, fatty liver, familial hypercholesterolemia, Ramadan fasting).
**Panels:** CBC (23), LFT (12), KFT (13), Lipid Profile (8), Blood Glucose (5) = 61 biomarkers, grouped by panel (the app shows them in catalog order).
**Source:** MedlinePlus Medical Tests (public domain). Paraphrased, not copied. Attribution is shown once in the app:
"Source: MedlinePlus, National Library of Medicine."

---

## Wording rules (for anyone reviewing or editing)

RepoCare is **informational only**. It does not diagnose, so the texts follow these rules:

1. Each text explains what the test measures and what a high or low result **can be related to**. It does not say
   what the person has.
2. **Common everyday factors come first** (for example dehydration, infections, smoking, pregnancy, iron intake).
   Serious diseases are described in broad terms ("bone marrow conditions", "some long-term conditions") and are
   not named one by one. This is a deliberate choice to avoid alarming people with a single result. Please tell us
   if a broad term hides something that **should** be said.
3. Each abnormal text ends by pointing to the doctor. Exceptions: low blood sugar ends with a symptom line; high potassium ends with "contact your doctor soon"; reassuring texts (low RDW, low AST, low GGT, low bilirubin, low uric acid) have no doctor line because they describe a usually harmless result. A general follow-up sentence is also shown once per report.
4. Medicines are mentioned only as general groups (for example "water pills", "antacids", "some medicines"). No brand or drug names, no doses, no "you should take/stop".
5. The app shows the value and the lab's reference range separately. These texts never repeat numbers.
6. Results are never combined (e.g. "low MCV + low hemoglobin means..."). Each test is explained on its own.

What we need from you, per entry:

- ✅ correct / ✏️ change (write the correction) / ❌ remove.
- Anything that sounds diagnostic, alarming, or misleading.
- Arabic: is the wording natural and medically correct for a Saudi reader?

Entries marked **✅ Verified** record what was checked, what changed, and the source.

### Shared texts (used by all biomarkers)

| Key | English | Arabic |
|-----|---------|--------|
| Normal | This result is within the reference range printed on your report. | هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك. |
| No comparison possible (`noFlag`) | This result has no reference range it can be compared with, so it is shown without a comparison. | لا يوجد نطاق مرجعي يمكن مقارنة هذه النتيجة به، لذلك تُعرض دون مقارنة. |
| Outside range, no specific text | This result is outside the reference range on your report. Its meaning depends on your other results and your health history. | هذه النتيجة خارج النطاق المرجعي في تقريرك، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| fallbackNote (report had no range; standard range used) | Your report does not include a reference range for this result, so it was compared with a standard reference range. | لا يحتوي تقريرك على نطاق مرجعي لهذه النتيجة، لذلك قورنت بنطاق مرجعي قياسي. |
| fallbackNormal (report had no range; standard range used) | It is within that range. | وهي ضمن هذا النطاق. |
| fallbackOutside (report had no range; standard range used) | It is outside that range. Its meaning depends on your other results and your health history. | وهي خارج هذا النطاق، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| Follow-up (once per report) | Some results are outside their reference ranges. A single result outside the range does not always mean a health problem. Consider discussing these results with your doctor. | بعض النتائج خارج النطاق المرجعي. النتيجة الواحدة خارج النطاق لا تعني دائماً وجود مشكلة صحية. يُنصح بمناقشة هذه النتائج مع طبيبك. |
| Source attribution (`sourceAttribution`, once per insight) | Source: MedlinePlus, National Library of Medicine. | المصدر: MedlinePlus، المكتبة الوطنية الطبية الأمريكية. |

---

## Part 1 — Complete Blood Count (CBC, 23)

#### Red blood cells


### HGB — Hemoglobin
Source: medlineplus.gov/lab-tests/hemoglobin-test

**About**
- EN: Hemoglobin is a protein in red blood cells that carries oxygen from your lungs to the rest of your body.
- AR: الهيموجلوبين بروتين داخل خلايا الدم الحمراء، ينقل الأكسجين من الرئتين إلى باقي أجزاء الجسم.

**Low**
- EN: A low hemoglobin can be related to anemia, which has many possible causes, such as low iron or vitamin B12, blood loss, or some long-term conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الهيموجلوبين قد يرتبط بفقر الدم (الأنيميا)، وله أسباب كثيرة مثل نقص الحديد أو فيتامين B12، أو فقدان الدم، أو بعض الحالات المزمنة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high hemoglobin can be related to dehydration, smoking, or living at high altitude. It can also be related to some lung, heart, or bone marrow conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الهيموجلوبين قد يرتبط بالجفاف أو التدخين أو العيش في المرتفعات، وقد يرتبط أيضاً ببعض حالات الرئة أو القلب أو نخاع العظم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### RBC — Red Blood Cell Count
Source: medlineplus.gov/lab-tests/red-blood-cell-rbc-count

**About**
- EN: This test counts the red blood cells in your blood. Red blood cells carry oxygen around your body.
- AR: يقيس هذا الفحص عدد خلايا الدم الحمراء في الدم، وهي الخلايا التي تنقل الأكسجين في الجسم.

**Low**
- EN: A low red blood cell count can be related to anemia, blood loss, low nutrition, pregnancy, or some long-term conditions such as kidney disease. Your doctor can tell you what it means for you.
- AR: انخفاض عدد خلايا الدم الحمراء قد يرتبط بفقر الدم، أو فقدان الدم، أو سوء التغذية، أو الحمل، أو بعض الحالات المزمنة مثل أمراض الكلى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high red blood cell count can be related to dehydration, smoking, high altitude, or sleep apnea. It can also be related to some heart or lung conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع عدد خلايا الدم الحمراء قد يرتبط بالجفاف أو التدخين أو العيش في المرتفعات أو انقطاع النفس أثناء النوم، وقد يرتبط أيضاً ببعض حالات القلب أو الرئة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### HCT — Hematocrit
Source: medlineplus.gov/lab-tests/hematocrit-test

**About**
- EN: Hematocrit is the percentage of your blood that is made up of red blood cells.
- AR: الهيماتوكريت هو نسبة خلايا الدم الحمراء من حجم الدم الكلي.

**Low**
- EN: A low hematocrit can be related to anemia, blood loss, or pregnancy. Your doctor can tell you what it means for you.
- AR: انخفاض الهيماتوكريت قد يرتبط بفقر الدم أو فقدان الدم أو الحمل. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high hematocrit is most often related to dehydration. It can also be related to high altitude or some heart or lung conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الهيماتوكريت يرتبط غالباً بالجفاف، وقد يرتبط أيضاً بالعيش في المرتفعات أو ببعض حالات القلب أو الرئة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### MCV — Mean Corpuscular Volume
Source: medlineplus.gov/lab-tests/red-blood-cell-rbc-indices

**About**
- EN: MCV is the average size of your red blood cells.
- AR: يقيس MCV متوسط حجم خلايا الدم الحمراء.

**Low**
- EN: Smaller red blood cells can be related to low iron or to some inherited blood conditions such as thalassemia trait, which is common in the region and usually harmless. Your doctor can tell you what it means for you.
- AR: صِغَر حجم خلايا الدم الحمراء قد يرتبط بنقص الحديد أو ببعض حالات الدم الوراثية مثل حمل صفة الثلاسيميا، وهي شائعة في المنطقة وغالباً غير ضارة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: Larger red blood cells can be related to low vitamin B12 or folate, liver conditions, or alcohol use. Your doctor can tell you what it means for you.
- AR: كِبَر حجم خلايا الدم الحمراء قد يرتبط بنقص فيتامين B12 أو حمض الفوليك، أو ببعض حالات الكبد، أو بتناول الكحول. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept and clarified. Beta-thalassemia trait is common in Saudi Arabia (premarital screening; highest in the Eastern Province and Jazan) and carriers are usually healthy with low MCV. Alcohol is a standard cause of large red cells and was moved to the end. Sources: Saudi Med J review of hemoglobinopathies; MedlinePlus RBC indices.

### MCH — Mean Corpuscular Hemoglobin
Source: medlineplus.gov/lab-tests/red-blood-cell-rbc-indices

**About**
- EN: MCH is the average amount of hemoglobin inside each red blood cell.
- AR: يقيس MCH متوسط كمية الهيموجلوبين داخل كل خلية دم حمراء.

**Low**
- EN: A low MCH can be related to low iron or to some inherited blood conditions. Your doctor can tell you what it means for you.
- AR: انخفاض MCH قد يرتبط بنقص الحديد أو ببعض حالات الدم الوراثية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high MCH can be related to low vitamin B12 or folate. Your doctor can tell you what it means for you.
- AR: ارتفاع MCH قد يرتبط بنقص فيتامين B12 أو حمض الفوليك. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### MCHC — Mean Corpuscular Hemoglobin Concentration
Source: medlineplus.gov/lab-tests/red-blood-cell-rbc-indices

**About**
- EN: MCHC shows how concentrated the hemoglobin is inside your red blood cells.
- AR: يوضح MCHC مدى تركيز الهيموجلوبين داخل خلايا الدم الحمراء.

**Low**
- EN: A low MCHC can be related to low iron or to some inherited blood conditions. Your doctor can tell you what it means for you.
- AR: انخفاض MCHC قد يرتبط بنقص الحديد أو ببعض حالات الدم الوراثية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high MCHC is less common. It can be related to some conditions that affect the shape or breakdown of red blood cells. Sometimes it reflects a measurement issue in the blood sample, and the lab may recheck it. Your doctor can tell you what it means for you.
- AR: ارتفاع MCHC أقل شيوعاً، وقد يرتبط ببعض الحالات التي تؤثر على شكل خلايا الدم الحمراء أو تكسّرها، وأحياناً يكون سببه خللاً في قياس العينة وقد يعيد المختبر الفحص. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed. CAP Today: a falsely high MCHC is most often caused by red-cell clumping, lipemia, or a very high WBC (sample/measurement factors, not handling), and labs treat it as a recheck signal. Wording now says "measurement issue in the blood sample".

### RDW_CV — Red Cell Distribution Width (CV)
Source: medlineplus.gov/lab-tests/rdw-red-cell-distribution-width

**About**
- EN: RDW shows how much your red blood cells vary in size. This value is given as a percentage.
- AR: يوضح RDW مدى اختلاف أحجام خلايا الدم الحمراء عن بعضها، ويُعطى هنا كنسبة مئوية.

**Low**
- EN: A low RDW means your red blood cells are very similar in size. It is not linked to any known health problem.
- AR: انخفاض RDW يعني أن أحجام خلايا الدم الحمراء متقاربة جداً، ولا يرتبط بأي مشكلة صحية معروفة.

> ✅ Verified (2026-10-16): Changed: low text added. MedlinePlus and The Blood Project agree a low RDW is not linked to any known disease.

**High**
- EN: A high RDW means your red blood cells vary more in size than usual. This can be related to low iron, vitamin B12, or folate, and is usually read together with your other blood results. Your doctor can tell you what it means for you.
- AR: ارتفاع RDW يعني أن أحجام خلايا الدم الحمراء متفاوتة أكثر من المعتاد، وقد يرتبط بنقص الحديد أو فيتامين B12 أو حمض الفوليك، ويُقرأ عادةً مع بقية نتائج الدم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### RDW_SD — Red Cell Distribution Width (SD)
Source: medlineplus.gov/lab-tests/rdw-red-cell-distribution-width (general; SD form not described there)

**About**
- EN: RDW-SD also shows how much your red blood cells vary in size, measured in a different way (in femtoliters).
- AR: يوضح RDW-SD أيضاً مدى اختلاف أحجام خلايا الدم الحمراء، لكنه يُقاس بطريقة مختلفة (بوحدة الفيمتولتر).

**Low**
- Same text as RDW_CV low.

**High**
- Same text as RDW_CV high.

> ✅ Verified (2026-10-16): Kept. RDW-SD and RDW-CV both describe red-cell size variation; RDW-SD is not affected by average cell size, so the same plain-language meaning applies (The Blood Project).

---

#### White blood cells

### WBC — White Blood Cell Count
Source: medlineplus.gov/lab-tests/white-blood-count-wbc

**About**
- EN: White blood cells are part of your immune system. They help your body fight infections.
- AR: خلايا الدم البيضاء جزء من جهاز المناعة، وتساعد الجسم على مقاومة العدوى.

**Low**
- EN: A low white blood cell count can be related to some viral infections, some medicines, autoimmune conditions, or conditions that affect the bone marrow. Your doctor can tell you what it means for you.
- AR: انخفاض عدد خلايا الدم البيضاء قد يرتبط ببعض العدوى الفيروسية، أو ببعض الأدوية، أو بأمراض المناعة الذاتية، أو بحالات تؤثر على نخاع العظم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high white blood cell count is often related to an infection or inflammation. It can also be related to stress, smoking, allergies, pregnancy, some medicines, or, less often, bone marrow conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع عدد خلايا الدم البيضاء يرتبط غالباً بالعدوى أو الالتهاب، وقد يرتبط أيضاً بالإجهاد أو التدخين أو الحساسية أو الحمل أو بعض الأدوية، وبشكل أقل بحالات تؤثر على نخاع العظم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. Broad wording is accurate (MedlinePlus WBC page) and follows our rule not to name serious diseases for a single value.

### Differential: percentages and absolute counts

A report may give each white cell type as a **percentage** (`_PCT`) of all white cells, as an **absolute count**
(`_ABS`), or both. The `about` text differs; the low/high text is shared. For percentages, one extra sentence is
added:

- EN: A percentage only shows this cell type's share of all white cells and can change when other types go up or down. The absolute count shows the actual number, so it is usually more useful.
- AR: النسبة المئوية توضح حصة هذا النوع من مجموع خلايا الدم البيضاء فقط، وقد تتغير عندما ترتفع أو تنخفض الأنواع الأخرى. أما العدد المطلق فيوضح العدد الفعلي، لذلك يكون عادةً أكثر فائدة.

> ✅ Verified (2026-10-16): Changed (clearer). CAP Today and Pathology Student: percentages only show the mix of cells and can hide a low or high actual number; absolute counts are preferred.

Source for all five: medlineplus.gov/lab-tests/blood-differential

### NEUT_PCT / NEUT_ABS — Neutrophils

**About**
- EN (PCT): Neutrophils are the most common type of white blood cell and are an early defense against infections. This result is their share of all white blood cells.
- AR (PCT): العدلات (Neutrophils) هي أكثر أنواع خلايا الدم البيضاء، وتعد خط الدفاع المبكر ضد العدوى. تمثل هذه النتيجة نسبتها من مجموع خلايا الدم البيضاء.
- EN (ABS): Neutrophils are the most common type of white blood cell and are an early defense against infections. This result is their number in your blood.
- AR (ABS): العدلات (Neutrophils) هي أكثر أنواع خلايا الدم البيضاء، وتعد خط الدفاع المبكر ضد العدوى. تمثل هذه النتيجة عددها في الدم.

**Low**
- EN: Low neutrophils can be related to some viral infections, some medicines, or conditions that affect the bone marrow. Some healthy people naturally have lower levels. Your doctor can tell you what it means for you.
- AR: انخفاض العدلات قد يرتبط ببعض العدوى الفيروسية، أو ببعض الأدوية، أو بحالات تؤثر على نخاع العظم. وبعض الأشخاص الأصحاء تكون مستوياتهم أقل بشكل طبيعي. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: High neutrophils are often related to a bacterial infection, inflammation, physical stress, or some medicines. Your doctor can tell you what it means for you.
- AR: ارتفاع العدلات يرتبط غالباً بعدوى بكتيرية، أو التهاب، أو إجهاد بدني، أو بعض الأدوية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. A 2022 study of 10,442 healthy adults in central Saudi Arabia found isolated benign neutropenia in about 2.8% (Int J Health Sci, Qassim University); Duffy-null-associated low neutrophil counts are also described in Middle Eastern populations.

### LYMPH_PCT / LYMPH_ABS — Lymphocytes

**About**
- EN: Lymphocytes are white blood cells that help your body recognize and fight germs, including viruses. (+ PCT/ABS ending as above)
- AR: الخلايا اللمفاوية (Lymphocytes) خلايا دم بيضاء تساعد الجسم على التعرّف على الجراثيم ومقاومتها، ومنها الفيروسات. (+ نهاية النسبة/العدد كما سبق)

**Low**
- EN: Low lymphocytes can be related to a recent illness, stress, some medicines, or conditions that affect the immune system. Your doctor can tell you what it means for you.
- AR: انخفاض الخلايا اللمفاوية قد يرتبط بمرض حديث، أو إجهاد، أو بعض الأدوية، أو بحالات تؤثر على جهاز المناعة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: High lymphocytes are often related to a viral infection. Less often, they can be related to other conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الخلايا اللمفاوية يرتبط غالباً بعدوى فيروسية، وبشكل أقل بحالات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### MONO_PCT / MONO_ABS — Monocytes

**About**
- EN: Monocytes are white blood cells that help destroy germs and clear away dead cells. (+ ending)
- AR: الخلايا الوحيدة (Monocytes) خلايا دم بيضاء تساعد على القضاء على الجراثيم وإزالة الخلايا الميتة. (+ النهاية)

**Low**
- null → shared text.

**High**
- EN: High monocytes can be related to an infection that is getting better, a long-lasting infection, or inflammation. Your doctor can tell you what it means for you.
- AR: ارتفاع الخلايا الوحيدة قد يرتبط بعدوى في مرحلة التعافي، أو عدوى طويلة الأمد، أو التهاب. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. The Blood Project lists the recovery phase after an illness as a common cause of mildly high monocytes.

### EOS_PCT / EOS_ABS — Eosinophils

**About**
- EN: Eosinophils are white blood cells involved in allergic reactions and in fighting parasites. (+ ending)
- AR: الحمضات (Eosinophils) خلايا دم بيضاء تشارك في تفاعلات الحساسية وفي مقاومة الطفيليات. (+ النهاية)

**Low**
- null → shared text.

**High**
- EN: High eosinophils are often related to allergies, asthma, eczema, or a parasite infection. Your doctor can tell you what it means for you.
- AR: ارتفاع الحمضات يرتبط غالباً بالحساسية أو الربو أو الإكزيما أو العدوى الطفيلية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### BASO_PCT / BASO_ABS — Basophils

**About**
- EN: Basophils are the least common white blood cells. They take part in allergic reactions. (+ ending)
- AR: القاعديات (Basophils) هي أقل أنواع خلايا الدم البيضاء، وتشارك في تفاعلات الحساسية. (+ النهاية)

**Low**
- null → shared text.

**High**
- EN: High basophils are uncommon. They can be related to allergies or inflammation, and less often to other conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع القاعديات غير شائع، وقد يرتبط بالحساسية أو الالتهاب، وبشكل أقل بحالات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

---

#### Platelets

### PLT — Platelet Count
Source: medlineplus.gov/lab-tests/platelet-tests

**About**
- EN: Platelets are small cell pieces that help your blood clot and stop bleeding.
- AR: الصفائح الدموية أجزاء خلوية صغيرة تساعد الدم على التجلط وإيقاف النزيف.

**Low**
- EN: A low platelet count can be related to a viral infection, some medicines, low vitamin B12 or folate, pregnancy, autoimmune conditions, or liver or bone marrow conditions. Sometimes platelets clump together in the tube, which makes the count look lower than it really is. Your doctor can tell you what it means for you.
- AR: انخفاض عدد الصفائح الدموية قد يرتبط بعدوى فيروسية، أو ببعض الأدوية، أو بنقص فيتامين B12 أو حمض الفوليك، أو بالحمل، أو بأمراض المناعة الذاتية، أو بحالات في الكبد أو نخاع العظم. وأحياناً تتكتل الصفائح داخل أنبوب العينة فيظهر العدد أقل من حقيقته. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high platelet count is often related to an infection, inflammation, low iron, or recent blood loss. Less often, it can be related to other conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع عدد الصفائح الدموية يرتبط غالباً بعدوى أو التهاب أو نقص الحديد أو فقدان دم حديث، وبشكل أقل بحالات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept "low iron" (iron deficiency is a common cause of reactive thrombocytosis, GPnotebook). Added the clumping sentence to the low text: platelet clumping in the tube can falsely lower the count.

### MPV — Mean Platelet Volume
Source: medlineplus.gov/lab-tests/mpv-blood-test

**About**
- EN: MPV is the average size of your platelets. It is usually read together with your platelet count.
- AR: يقيس MPV متوسط حجم الصفائح الدموية، ويُقرأ عادةً مع عدد الصفائح.

**Low**
- EN: A low MPV can mean that fewer new platelets are being made. On its own it does not point to a specific condition. Your doctor can tell you what it means for you.
- AR: انخفاض MPV قد يعني أن الجسم ينتج عدداً أقل من الصفائح الجديدة، ولا يشير وحده إلى حالة محددة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high MPV can mean that your body is making new platelets, which are larger. On its own it does not point to a specific condition. Your doctor can tell you what it means for you.
- AR: ارتفاع MPV قد يعني أن الجسم ينتج صفائح جديدة، وهي عادةً أكبر حجماً، ولا يشير وحده إلى حالة محددة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### PDW_CV — Platelet Distribution Width
Source: none on MedlinePlus Medical Tests.

**About**
- EN: PDW shows how much your platelets vary in size. It is usually read together with your other platelet results, and results can differ between laboratories.
- AR: يوضح PDW مدى اختلاف أحجام الصفائح الدموية عن بعضها، ويُقرأ عادةً مع بقية نتائج الصفائح، وقد تختلف نتائجه من مختبر لآخر.

**Low / High**
- null → shared text.

> ✅ Verified (2026-10-16): Kept, and added that results differ between laboratories (Clin Chem Lab Med: PDW is method-dependent and hard to standardise).

### PCT — Plateletcrit
Source: none on MedlinePlus Medical Tests.

**About**
- EN: Plateletcrit is the percentage of your blood volume made up of platelets. It is usually read together with your platelet count.
- AR: البلاتليتكريت (Plateletcrit) هو نسبة الصفائح الدموية من حجم الدم، ويُقرأ عادةً مع عدد الصفائح.

**Low / High**
- null → shared text.

> ✅ Verified (2026-10-16): Kept. Plateletcrit = share of blood volume made up of platelets; standard definition.

---

## Part 2 — Liver Function Tests (LFT, 12)

### ALT — Alanine Aminotransferase
Source: medlineplus.gov/lab-tests/alt-blood-test

**About**
- EN: ALT is an enzyme found mainly in the liver. When liver cells are irritated or damaged, more ALT is released into the blood.
- AR: ALT إنزيم يوجد بشكل رئيسي في الكبد، وعندما تتهيّج خلايا الكبد أو تتضرر يزيد خروجه إلى الدم.

**Low**
- EN: A low ALT is uncommon and is usually read together with your other results. Your doctor can tell you what it means for you.
- AR: انخفاض ALT غير شائع، ويُقرأ عادةً مع بقية نتائجك. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high ALT is often related to fat build-up in the liver (fatty liver), which is common and linked to excess weight and diabetes. It can also be related to some medicines or supplements, a viral infection, intense exercise, alcohol, or other liver conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع ALT يرتبط غالباً بتراكم الدهون في الكبد (الكبد الدهني)، وهي حالة شائعة ترتبط بالوزن الزائد والسكري. وقد يرتبط أيضاً ببعض الأدوية أو المكملات، أو بعدوى فيروسية، أو بالتمارين الشاقة، أو بالكحول، أو بحالات أخرى في الكبد. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed. Fatty liver (MASLD) is the leading common cause of raised liver enzymes (Cleveland Clinic) and affects about 44% of Saudi adults (Saudi J Gastroenterol 2024, GBD data). It now leads the list.

### AST — Aspartate Aminotransferase
Source: medlineplus.gov/lab-tests/ast-test

**About**
- EN: AST is an enzyme found mainly in the liver, and also in the heart and muscles.
- AR: AST إنزيم يوجد بشكل رئيسي في الكبد، ويوجد أيضاً في القلب والعضلات.

**Low**
- EN: A low AST is usually considered normal.
- AR: انخفاض AST يُعتبر عادةً أمراً طبيعياً.

**High**
- EN: A high AST can be related to the liver being under strain, for example from fatty liver, some medicines, a viral infection, or alcohol. Because AST is also found in muscles and the heart, intense exercise, a muscle injury, or heart problems can raise it too. Your doctor can tell you what it means for you.
- AR: ارتفاع AST قد يرتبط بإجهاد الكبد، مثلاً بسبب الكبد الدهني أو بعض الأدوية أو عدوى فيروسية أو الكحول. وبما أن AST يوجد أيضاً في العضلات والقلب، فقد ترفعه التمارين الشاقة أو إصابة العضلات أو مشاكل القلب. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### ALP — Alkaline Phosphatase
Source: medlineplus.gov/lab-tests/alkaline-phosphatase

**About**
- EN: ALP is an enzyme found mostly in the liver, the bile ducts, and the bones.
- AR: ALP إنزيم يوجد غالباً في الكبد والقنوات الصفراوية والعظام.

**Low**
- EN: A low ALP is less common. It can be related to low zinc or protein, low nutrition, thyroid conditions, or some medicines such as birth control pills. Your doctor can tell you what it means for you.
- AR: انخفاض ALP أقل شيوعاً، وقد يرتبط بنقص الزنك أو البروتين، أو سوء التغذية، أو حالات الغدة الدرقية، أو بعض الأدوية مثل حبوب منع الحمل. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high ALP is normal in growing children and teenagers and during pregnancy. It can also be related to the liver or bile ducts, bone conditions, some medicines, or a fatty meal before the test. Your doctor can tell you what it means for you.
- AR: ارتفاع ALP يكون طبيعياً عند الأطفال والمراهقين في مرحلة النمو وأثناء الحمل، وقد يرتبط أيضاً بالكبد أو القنوات الصفراوية، أو بحالات في العظام، أو ببعض الأدوية، أو بتناول وجبة دسمة قبل الفحص. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### GGT — Gamma-Glutamyl Transferase
Source: medlineplus.gov/lab-tests/gamma-glutamyl-transferase-ggt-test

**About**
- EN: GGT is an enzyme found mainly in the liver. Its level can rise when the liver or bile ducts are irritated.
- AR: GGT إنزيم يوجد بشكل رئيسي في الكبد، وقد يرتفع مستواه عندما يتهيّج الكبد أو القنوات الصفراوية.

**Low**
- EN: A low GGT is usually not a cause for concern.
- AR: انخفاض GGT لا يدعو للقلق عادةً.

**High**
- EN: A high GGT can be related to fatty liver, some medicines, alcohol, smoking, diabetes, or liver or bile duct conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع GGT قد يرتبط بالكبد الدهني، أو ببعض الأدوية، أو بالكحول، أو بالتدخين، أو بالسكري، أو بحالات في الكبد أو القنوات الصفراوية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed. Cleveland Clinic lists fatty liver, medicines, smoking and diabetes alongside alcohol; alcohol is kept but no longer first.

### BILIRUBIN_TOTAL — Total Bilirubin
Source: medlineplus.gov/lab-tests/bilirubin-blood-test

**About**
- EN: Bilirubin is a yellow substance made when old red blood cells break down. The liver removes it from the body through bile. Very high levels can make the skin and eyes look yellow.
- AR: البيليروبين مادة صفراء تتكوّن عند تكسّر خلايا الدم الحمراء القديمة، ويتخلص منها الكبد عن طريق العصارة الصفراوية. المستويات المرتفعة جداً قد تسبب اصفرار الجلد والعينين.

**Low**
- EN: A low bilirubin is usually not a cause for concern. Some medicines can lower it.
- AR: انخفاض البيليروبين لا يدعو للقلق عادةً، وقد تخفضه بعض الأدوية.

**High**
- EN: A high bilirubin can be related to red blood cells breaking down faster than usual, the liver, or a blockage in the bile ducts. Strenuous exercise, some medicines, and some foods can also raise it. A mild increase is sometimes caused by a common, harmless inherited condition called Gilbert syndrome. Your doctor can tell you what it means for you.
- AR: ارتفاع البيليروبين قد يرتبط بتكسّر خلايا الدم الحمراء أسرع من المعتاد، أو بالكبد، أو بانسداد في القنوات الصفراوية. وقد ترفعه أيضاً التمارين الشاقة وبعض الأدوية وبعض الأطعمة. وأحياناً يكون الارتفاع البسيط بسبب حالة وراثية شائعة وغير ضارة تُسمّى متلازمة جيلبرت. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: Gilbert syndrome is now named. NHS (Newcastle): affects about 4-7% of people and is harmless; naming it helps users ask their doctor about it.

### BILIRUBIN_DIRECT — Direct Bilirubin
Source: general (MedlinePlus names direct/indirect but does not explain them)

**About**
- EN: Direct bilirubin is the part of bilirubin that the liver has already processed so it can be removed in bile.
- AR: البيليروبين المباشر هو الجزء الذي عالجه الكبد ليتم التخلص منه عبر العصارة الصفراوية.

**Low**
- null → shared text.

**High**
- EN: A high direct bilirubin can be related to the liver or to the flow of bile, for example a blockage in the bile ducts. Your doctor can tell you what it means for you.
- AR: ارتفاع البيليروبين المباشر قد يرتبط بالكبد أو بتدفق العصارة الصفراوية، مثل وجود انسداد في القنوات الصفراوية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. Direct = conjugated (liver-processed) bilirubin; a raised level points to the liver or bile flow. Gilbert syndrome raises only the indirect part (NHS Newcastle).

### BILIRUBIN_INDIRECT — Indirect Bilirubin
Source: general (as above)

**About**
- EN: Indirect bilirubin is the part of bilirubin that has not yet been processed by the liver.
- AR: البيليروبين غير المباشر هو الجزء الذي لم يعالجه الكبد بعد.

**Low**
- null → shared text.

**High**
- EN: A high indirect bilirubin can be related to red blood cells breaking down faster than usual. A mild increase is often caused by a common, harmless inherited condition called Gilbert syndrome, and can show up more after fasting (including Ramadan fasting) or illness. Your doctor can tell you what it means for you.
- AR: ارتفاع البيليروبين غير المباشر قد يرتبط بتكسّر خلايا الدم الحمراء أسرع من المعتاد. والارتفاع البسيط يكون غالباً بسبب حالة وراثية شائعة وغير ضارة تُسمّى متلازمة جيلبرت، وقد يظهر أكثر بعد الصيام (ومنه صيام رمضان) أو المرض. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: Gilbert syndrome named, Ramadan added. Fasting, illness, stress and exertion trigger the rise (NHS Newcastle), and a case report describes Ramadan fasting raising bilirubin in Gilbert syndrome (J Clin Gastroenterol 1994).

### TOTAL_PROTEIN — Total Protein
Source: medlineplus.gov/lab-tests/total-protein-and-albumin-globulin-a-g-ratio

**About**
- EN: This test measures all the protein in your blood, mainly albumin and globulins. Proteins help build and repair the body and support the immune system.
- AR: يقيس هذا الفحص كمية البروتين الكلية في الدم، وأهمها الألبومين والجلوبيولين. تساعد البروتينات على بناء الجسم وإصلاحه ودعم جهاز المناعة.

**Low**
- EN: A low total protein can be related to low nutrition, problems absorbing food, or liver or kidney conditions. Your doctor can tell you what it means for you.
- AR: انخفاض البروتين الكلي قد يرتبط بسوء التغذية، أو بمشاكل في امتصاص الطعام، أو بحالات في الكبد أو الكلى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high total protein can be related to dehydration, a long-lasting infection or inflammation, or, less often, other conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع البروتين الكلي قد يرتبط بالجفاف، أو بعدوى أو التهاب طويل الأمد، وبشكل أقل بحالات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. Cleveland Clinic lists dehydration first among causes of high blood protein, plus chronic inflammation and infections.

### ALBUMIN — Albumin
Source: medlineplus.gov/lab-tests/albumin-blood-test

**About**
- EN: Albumin is the main protein in your blood and is made by the liver. It helps keep fluid inside your blood vessels and carries hormones, vitamins, and medicines.
- AR: الألبومين هو البروتين الرئيسي في الدم، ويصنعه الكبد. يساعد على إبقاء السوائل داخل الأوعية الدموية، وينقل الهرمونات والفيتامينات والأدوية.

**Low**
- EN: A low albumin can be related to low protein intake, not eating for a day or two, an infection, pregnancy, some medicines, or liver, kidney, digestive, or thyroid conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الألبومين قد يرتبط بقلة تناول البروتين، أو عدم الأكل ليوم أو يومين، أو بعدوى، أو بالحمل، أو ببعض الأدوية، أو بحالات في الكبد أو الكلى أو الجهاز الهضمي أو الغدة الدرقية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high albumin is most often related to dehydration. Some medicines can also raise it. Your doctor can tell you what it means for you.
- AR: ارتفاع الألبومين يرتبط غالباً بالجفاف، وقد ترفعه أيضاً بعض الأدوية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### GLOBULIN — Globulin
Source: medlineplus.gov/lab-tests/total-protein-and-albumin-globulin-a-g-ratio

**About**
- EN: Globulins are a group of blood proteins. Some help fight infections, and others carry nutrients.
- AR: الجلوبيولينات مجموعة من بروتينات الدم، بعضها يساعد على مقاومة العدوى وبعضها ينقل العناصر الغذائية.

**Low**
- EN: A low globulin can be related to liver or kidney conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الجلوبيولين قد يرتبط بحالات في الكبد أو الكلى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high globulin can be related to dehydration, a long-lasting infection, autoimmune conditions, or other conditions that affect the immune system. Your doctor can tell you what it means for you.
- AR: ارتفاع الجلوبيولين قد يرتبط بالجفاف، أو بعدوى طويلة الأمد، أو بأمراض المناعة الذاتية، أو بحالات أخرى تؤثر على جهاز المناعة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: dehydration added (Cleveland Clinic globulin test page). Broad wording kept for blood cancers.

### AG_RATIO — Albumin/Globulin Ratio
Source: medlineplus.gov/lab-tests/total-protein-and-albumin-globulin-a-g-ratio

**About**
- EN: The A/G ratio compares the amount of albumin to the amount of globulin in your blood.
- AR: نسبة A/G تقارن كمية الألبومين بكمية الجلوبيولين في الدم.

**Low**
- EN: A low A/G ratio can be related to liver, kidney, or autoimmune conditions. Your doctor can tell you what it means for you.
- AR: انخفاض نسبة A/G قد يرتبط بحالات في الكبد أو الكلى أو بأمراض المناعة الذاتية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- null → shared text.

### AST_ALT_RATIO — AST/ALT Ratio
Source: none on MedlinePlus Medical Tests.

**About**
- EN: This ratio compares AST to ALT. Doctors sometimes use it together with other results to understand changes in liver enzymes.
- AR: هذه النسبة تقارن AST بـ ALT، ويستخدمها الأطباء أحياناً مع نتائج أخرى لفهم التغيرات في إنزيمات الكبد.

**Low / High**
- null → shared text.

> ✅ Verified (2026-10-16): Kept with no low/high text. A 2024 review (Cureus) says the ratio has no standard reference range and is not a specific diagnostic tool.

---

## Part 3 — Kidney Function Tests (KFT, 13)

### CREATININE — Creatinine
Source: medlineplus.gov/lab-tests/creatinine-test

**About**
- EN: Creatinine is a waste product made by your muscles during normal use. Your kidneys filter it out of the blood. Its level also depends on muscle mass, diet, age, and activity, so it is usually read together with eGFR.
- AR: الكرياتينين فضلات تنتجها العضلات أثناء عملها الطبيعي، وتقوم الكلى بتصفيتها من الدم. يعتمد مستواه أيضاً على الكتلة العضلية والغذاء والعمر والنشاط، لذلك يُقرأ عادةً مع eGFR.

**Low**
- EN: A low creatinine is uncommon. It can be related to lower muscle mass, low nutrition, or a long illness. Your doctor can tell you what it means for you.
- AR: انخفاض الكرياتينين غير شائع، وقد يرتبط بقلة الكتلة العضلية أو سوء التغذية أو المرض لفترة طويلة. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high creatinine can be related to dehydration, intense exercise, eating a lot of meat before the test, creatine supplements, or some medicines. It can also mean your kidneys are filtering less than expected. Your doctor can tell you what it means for you.
- AR: ارتفاع الكرياتينين قد يرتبط بالجفاف، أو التمارين الشاقة، أو تناول كمية كبيرة من اللحوم قبل الفحص، أو مكملات الكرياتين، أو ببعض الأدوية. وقد يعني أيضاً أن الكلى تصفّي الدم بأقل من المتوقع. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: creatine supplements added to the high creatinine text and the low eGFR text. A published case report shows creatine use and high muscle mass falsely raised creatinine and lowered eGFR.

### EGFR — Estimated Glomerular Filtration Rate
Source: medlineplus.gov/lab-tests/glomerular-filtration-rate-gfr-test

**About**
- EN: eGFR estimates how well your kidneys filter your blood. It is calculated from your creatinine level together with your age and sex.
- AR: يقدّر eGFR مدى كفاءة الكلى في تصفية الدم، ويُحسب من مستوى الكرياتينين مع العمر والجنس.

**Low**
- EN: A low eGFR can mean your kidneys are filtering less than expected. One result does not confirm a kidney problem, because muscle mass, diet, creatine supplements, and some medicines can affect the estimate. Your doctor may repeat the test or order others. Your doctor can tell you what it means for you.
- AR: انخفاض eGFR قد يعني أن الكلى تصفّي الدم بأقل من المتوقع. والنتيجة الواحدة لا تؤكد وجود مشكلة في الكلى، لأن الكتلة العضلية والغذاء ومكملات الكرياتين وبعض الأدوية قد تؤثر على التقدير، وقد يعيد طبيبك الفحص أو يطلب فحوصات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- null → shared text.

> ✅ Verified (2026-10-16): Kept. NKF/ASN recommend the race-free CKD-EPI 2021 creatinine equation, which uses creatinine, age and sex.

### UREA — Urea
Source: medlineplus.gov/lab-tests/bun-blood-urea-nitrogen

**About**
- EN: Urea is a waste product made when your body breaks down protein. Your kidneys remove it in urine.
- AR: اليوريا فضلات تتكوّن عندما يكسّر الجسم البروتين، وتتخلص منها الكلى عن طريق البول.

**Low**
- EN: A low urea can be related to eating little protein, low nutrition, or some liver conditions. Your doctor can tell you what it means for you.
- AR: انخفاض اليوريا قد يرتبط بقلة تناول البروتين، أو سوء التغذية، أو ببعض حالات الكبد. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high urea can be related to dehydration, a high-protein diet, some medicines, or your kidneys filtering less than expected. Levels also tend to rise with age. Your doctor can tell you what it means for you.
- AR: ارتفاع اليوريا قد يرتبط بالجفاف، أو بنظام غذائي غني بالبروتين، أو ببعض الأدوية، أو بأن الكلى تصفّي الدم بأقل من المتوقع. كما تميل المستويات إلى الارتفاع مع التقدم في العمر. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### BUN — Blood Urea Nitrogen
Source: medlineplus.gov/lab-tests/bun-blood-urea-nitrogen

**About**
- EN: BUN measures the nitrogen part of urea, a waste product made when your body breaks down protein. Your kidneys remove it in urine.
- AR: يقيس BUN جزء النيتروجين في اليوريا، وهي فضلات تتكوّن عندما يكسّر الجسم البروتين، وتتخلص منها الكلى عن طريق البول.

**Low / High**
- Same texts as UREA (replace "urea" with "BUN").

### URIC_ACID — Uric Acid
Source: medlineplus.gov/lab-tests/uric-acid-test

**About**
- EN: Uric acid is a waste product made when your body breaks down purines, which come from your own cells and from some foods and drinks. Your kidneys remove most of it in urine.
- AR: حمض اليوريك فضلات تتكوّن عندما يكسّر الجسم مواد تسمى البيورينات، وتأتي من خلايا الجسم ومن بعض الأطعمة والمشروبات. وتتخلص الكلى من معظمه عن طريق البول.

**Low**
- EN: A low uric acid is uncommon and usually does not cause health problems.
- AR: انخفاض حمض اليوريك غير شائع، ولا يسبب مشاكل صحية عادةً.

**High**
- EN: A high uric acid can be related to eating a lot of red meat, organ meats, or some seafood, sugary drinks, alcohol, excess weight, some medicines, or the kidneys removing less of it. It is linked to gout and kidney stones, but many people with high levels have no problems. Your doctor can tell you what it means for you.
- AR: ارتفاع حمض اليوريك قد يرتبط بكثرة تناول اللحوم الحمراء أو الأعضاء الداخلية (مثل الكبدة) أو بعض المأكولات البحرية، أو المشروبات السكرية، أو الكحول، أو الوزن الزائد، أو ببعض الأدوية، أو بأن الكلى تتخلص منه بكمية أقل. ويرتبط بمرض النقرس وحصى الكلى، لكن كثيراً من الأشخاص ذوي المستويات المرتفعة لا يعانون من أي مشاكل. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### SODIUM — Sodium
Source: medlineplus.gov/lab-tests/sodium-blood-test

**About**
- EN: Sodium is an electrolyte that helps control the amount of fluid in your body and helps your nerves and muscles work.
- AR: الصوديوم من الأملاح المعدنية (الإلكتروليتات)، ويساعد على تنظيم كمية السوائل في الجسم وعلى عمل الأعصاب والعضلات.

**Low**
- EN: A low sodium can be related to vomiting or diarrhea, drinking a lot of fluid, some medicines (including some pain relievers), or conditions that make the body hold extra fluid, such as heart, liver, or kidney conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الصوديوم قد يرتبط بالقيء أو الإسهال، أو شرب كميات كبيرة من السوائل، أو ببعض الأدوية (ومنها بعض مسكنات الألم)، أو بحالات تجعل الجسم يحتفظ بسوائل زائدة مثل حالات القلب أو الكبد أو الكلى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high sodium is most often related to dehydration, for example from not drinking enough, diarrhea, or some medicines. Less often, it can be related to kidney or hormone conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الصوديوم يرتبط غالباً بالجفاف، مثلاً بسبب قلة شرب الماء أو الإسهال أو بعض الأدوية، وبشكل أقل بحالات في الكلى أو الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### POTASSIUM — Potassium
Source: medlineplus.gov/lab-tests/potassium-blood-test

**About**
- EN: Potassium is an electrolyte that your heart, muscles, and nerves need to work properly.
- AR: البوتاسيوم من الأملاح المعدنية (الإلكتروليتات)، ويحتاجه القلب والعضلات والأعصاب لتعمل بشكل سليم.

**Low**
- EN: A low potassium can be related to vomiting, diarrhea, heavy sweating, some medicines such as water pills, using a lot of laxatives, or some hormone conditions. Your doctor can tell you what it means for you.
- AR: انخفاض البوتاسيوم قد يرتبط بالقيء أو الإسهال أو التعرّق الشديد، أو ببعض الأدوية مثل مدرّات البول، أو بكثرة استخدام الملينات، أو ببعض حالات الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high potassium can be related to some medicines or supplements, kidney conditions, or injury. Sometimes the result is falsely raised by how the blood sample was taken or handled. Because a high potassium can affect the heart, contact your doctor soon about this result.
- AR: ارتفاع البوتاسيوم قد يرتبط ببعض الأدوية أو المكملات، أو بحالات في الكلى، أو بإصابة. وأحياناً تكون النتيجة مرتفعة بشكل غير حقيقي بسبب طريقة سحب العينة أو التعامل معها. وبما أن ارتفاع البوتاسيوم قد يؤثر على القلب، تواصل مع طبيبك قريباً بخصوص هذه النتيجة.

> ✅ Verified (2026-10-16): Changed. A sample problem (hemolysis) causes a large share of high results (West J Emerg Med), but a true high potassium is linked to higher mortality and needs quick action. The text now names both, and the closing asks the user to contact their doctor soon.

### CHLORIDE — Chloride
Source: medlineplus.gov/lab-tests/chloride-blood-test

**About**
- EN: Chloride is an electrolyte that comes mainly from salt. It helps control body fluids, blood pressure, and the body's acid-base balance.
- AR: الكلوريد من الأملاح المعدنية (الإلكتروليتات)، ويأتي غالباً من ملح الطعام. يساعد على تنظيم سوائل الجسم وضغط الدم وتوازن الحمض والقاعدة في الجسم.

**Low**
- EN: A low chloride can be related to vomiting, drinking a lot of fluid, some medicines such as antacids, or some heart, lung, or hormone conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الكلوريد قد يرتبط بالقيء، أو شرب كميات كبيرة من السوائل، أو ببعض الأدوية مثل مضادات الحموضة، أو ببعض حالات القلب أو الرئة أو الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high chloride can be related to dehydration, diarrhea, kidney conditions, or changes in the body's acid-base balance. Your doctor can tell you what it means for you.
- AR: ارتفاع الكلوريد قد يرتبط بالجفاف، أو الإسهال، أو بحالات في الكلى، أو بتغيّر في توازن الحمض والقاعدة في الجسم. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### BICARBONATE — Bicarbonate (CO2)
Source: medlineplus.gov/lab-tests/carbon-dioxide-co2-in-blood

**About**
- EN: Bicarbonate helps keep the right balance of acids and bases in your body. Some reports call it CO2.
- AR: البيكربونات تساعد على الحفاظ على التوازن الصحيح بين الأحماض والقواعد في الجسم، وتُسمّى في بعض التقارير CO2.

**Low**
- EN: A low bicarbonate can be related to long-lasting diarrhea, fast breathing, kidney or liver conditions, or poorly controlled diabetes. Your doctor can tell you what it means for you.
- AR: انخفاض البيكربونات قد يرتبط بالإسهال المستمر، أو التنفس السريع، أو بحالات في الكلى أو الكبد، أو بسكري غير منضبط. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high bicarbonate can be related to vomiting, dehydration, some medicines, or some lung or hormone conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع البيكربونات قد يرتبط بالقيء، أو الجفاف، أو ببعض الأدوية، أو ببعض حالات الرئة أو الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### CALCIUM — Calcium
Source: medlineplus.gov/lab-tests/calcium-blood-test

**About**
- EN: Calcium is a mineral stored mostly in your bones and teeth. The small amount in your blood helps your nerves, muscles, and heart work. Part of it is carried by albumin, so a low albumin can lower the calcium result.
- AR: الكالسيوم معدن يُخزَّن غالباً في العظام والأسنان، والكمية القليلة الموجودة في الدم تساعد على عمل الأعصاب والعضلات والقلب. يُنقل جزء منه مع الألبومين، لذلك قد يؤدي انخفاض الألبومين إلى انخفاض نتيجة الكالسيوم.

**Low**
- EN: A low calcium can be related to a low albumin, low vitamin D or magnesium, not getting enough calcium from food, or some kidney or hormone conditions. Your doctor can tell you what it means for you.
- AR: انخفاض الكالسيوم قد يرتبط بانخفاض الألبومين، أو نقص فيتامين D أو المغنيسيوم، أو قلة الكالسيوم في الغذاء، أو ببعض حالات الكلى أو الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high calcium can be related to taking too much vitamin D, overactive parathyroid glands, or some bone or other conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الكالسيوم قد يرتبط بالإفراط في تناول فيتامين D، أو بفرط نشاط الغدد جارات الدرقية، أو ببعض حالات العظام أو حالات أخرى. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. Overactive parathyroid glands and cancer cause about 90% of high calcium (GPnotebook). Parathyroid is named; cancer stays under "other conditions" per our wording rule.

### PHOSPHORUS — Phosphorus (Phosphate)
Source: medlineplus.gov/lab-tests/phosphate-in-blood

**About**
- EN: Phosphorus is a mineral that works with calcium to build strong bones and teeth. It also helps your body make energy and helps your nerves and muscles work. Children normally have higher levels.
- AR: الفوسفور معدن يعمل مع الكالسيوم لبناء عظام وأسنان قوية، ويساعد الجسم على إنتاج الطاقة وعلى عمل الأعصاب والعضلات. ويكون مستواه أعلى عند الأطفال بشكل طبيعي.

**Low**
- EN: A mildly low phosphorus is often not a health problem. It can be related to low vitamin D, low nutrition, alcohol, some antacids or water pills, or hormone conditions. Your doctor can tell you what it means for you.
- AR: الانخفاض البسيط في الفوسفور لا يمثل مشكلة صحية في الغالب، وقد يرتبط بنقص فيتامين D، أو سوء التغذية، أو الكحول، أو ببعض مضادات الحموضة أو مدرّات البول، أو بحالات الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A high phosphorus can be related to your kidneys removing less of it, some medicines, laxatives, or enemas, or hormone conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الفوسفور قد يرتبط بأن الكلى تتخلص منه بكمية أقل، أو ببعض الأدوية أو الملينات أو الحقن الشرجية، أو بحالات الهرمونات. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### UREA_CREATININE_RATIO — Urea/Creatinine Ratio
Source: none on MedlinePlus Medical Tests.

**About**
- EN: This ratio compares urea to creatinine. Doctors use it with other results to understand possible reasons for changes in kidney tests.
- AR: هذه النسبة تقارن اليوريا بالكرياتينين، ويستخدمها الأطباء مع نتائج أخرى لفهم الأسباب المحتملة للتغيرات في فحوصات الكلى.

**Low**
- null → shared text.

**High**
- EN: A high ratio can be related to dehydration or a high-protein diet. Less often, it can be related to bleeding in the stomach or intestines. Your doctor can tell you what it means for you.
- AR: ارتفاع هذه النسبة قد يرتبط بالجفاف أو بنظام غذائي غني بالبروتين، وبشكل أقل بنزيف في المعدة أو الأمعاء. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: upper GI bleeding added as a less common cause; dehydration and high protein intake stay first.

### BUN_CREATININE_RATIO — BUN/Creatinine Ratio
Source: none on MedlinePlus Medical Tests.

**About / Low / High**
- Same texts as UREA_CREATININE_RATIO (replace "urea" with "BUN").

---

## Part 4 — Lipid Profile (8)

### TOTAL_CHOLESTEROL — Total Cholesterol
Source: medlineplus.gov/lab-tests/cholesterol-levels

**About**
- EN: Total cholesterol is the amount of all the cholesterol in your blood, including LDL and HDL. Your body needs some cholesterol, but too much can build up in blood vessels.
- AR: الكوليسترول الكلي هو مجموع الكوليسترول في الدم، ويشمل LDL و HDL. يحتاج الجسم إلى قدر من الكوليسترول، لكن زيادته قد تؤدي إلى تراكمه في الأوعية الدموية.

**Low**
- null → shared text.

**High**
- EN: A high total cholesterol can be related to a diet high in saturated fat, excess weight, low physical activity, smoking, or family history. Over time, high cholesterol can raise the risk of heart disease. Your doctor can tell you what it means for you.
- AR: ارتفاع الكوليسترول الكلي قد يرتبط بنظام غذائي غني بالدهون المشبعة، أو الوزن الزائد، أو قلة النشاط البدني، أو التدخين، أو التاريخ العائلي. ومع الوقت قد يزيد ارتفاع الكوليسترول من خطر الإصابة بأمراض القلب. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept "family history". Familial hypercholesterolemia is estimated at about 1 in 232 in the Gulf and is more common in Saudi Arabia because of consanguinity (Front Med 2021).

### TRIGLYCERIDES — Triglycerides
Source: medlineplus.gov/triglycerides.html, medlineplus.gov/lab-tests/cholesterol-levels

**About**
- EN: Triglycerides are the most common type of fat in your body. They come from food and from extra calories your body stores for energy. Eating before the test can raise the result.
- AR: الدهون الثلاثية هي أكثر أنواع الدهون في الجسم، وتأتي من الطعام ومن السعرات الزائدة التي يخزّنها الجسم للطاقة. تناول الطعام قبل الفحص قد يرفع النتيجة.

**Low**
- null → shared text.

**High**
- EN: High triglycerides can be related to eating more calories than you burn (especially sugar), alcohol, excess weight, smoking, poorly controlled diabetes, some medicines, or thyroid, kidney, or liver conditions. Your doctor can tell you what it means for you.
- AR: ارتفاع الدهون الثلاثية قد يرتبط بتناول سعرات أكثر مما يحرقه الجسم (خاصة السكريات)، أو الكحول، أو الوزن الزائد، أو التدخين، أو سكري غير منضبط، أو ببعض الأدوية، أو بحالات في الغدة الدرقية أو الكلى أو الكبد. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept. The MedlinePlus copyright page confirms health topic summaries are public domain, like the medical test pages.

### HDL_C — HDL Cholesterol
Source: medlineplus.gov/lab-tests/cholesterol-levels

**About**
- EN: HDL is often called "good" cholesterol because it helps carry extra cholesterol away from your blood vessels. A higher HDL is generally better.
- AR: يُسمّى HDL غالباً بالكوليسترول "الجيد" لأنه يساعد على نقل الكوليسترول الزائد بعيداً عن الأوعية الدموية، وارتفاعه يُعتبر أفضل بشكل عام.

**Low**
- EN: A low HDL can be related to smoking, low physical activity, or excess weight. A low HDL can raise the risk of heart disease over time. Your doctor can tell you what it means for you.
- AR: انخفاض HDL قد يرتبط بالتدخين أو قلة النشاط البدني أو الوزن الزائد، وقد يزيد مع الوقت من خطر الإصابة بأمراض القلب. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

**High**
- EN: A higher HDL is usually considered good for heart health. Very high levels are not always more protective, so your doctor can tell you what your result means.
- AR: ارتفاع HDL يُعتبر جيداً لصحة القلب بشكل عام، لكن المستويات المرتفعة جداً ليست دائماً أكثر حماية، لذلك يستطيع طبيبك أن يوضح لك ما تعنيه نتيجتك.

> ✅ Verified (2026-10-16): Changed. A 2024 meta-analysis (about 1 million people) found very high HDL (80 mg/dL or more) is not more protective and may raise cardiovascular death above roughly 94 mg/dL in men and 116 mg/dL in women. The high text now says this.

### LDL_C — LDL Cholesterol
Source: medlineplus.gov/lab-tests/cholesterol-levels

**About**
- EN: LDL is often called "bad" cholesterol because too much of it can build up as plaque in your blood vessels. A lower LDL is generally better. Some labs calculate it from other results instead of measuring it directly.
- AR: يُسمّى LDL غالباً بالكوليسترول "الضار" لأن زيادته قد تتراكم على شكل ترسبات في الأوعية الدموية، وانخفاضه يُعتبر أفضل بشكل عام. بعض المختبرات تحسبه من نتائج أخرى بدلاً من قياسه مباشرة.

**Low**
- null → shared text.

**High**
- EN: A high LDL can be related to a diet high in saturated fat, excess weight, smoking, low physical activity, stress, or family history. Over time, it can raise the risk of heart attack and stroke. Your doctor can tell you what it means for you.
- AR: ارتفاع LDL قد يرتبط بنظام غذائي غني بالدهون المشبعة، أو الوزن الزائد، أو التدخين، أو قلة النشاط البدني، أو التوتر، أو التاريخ العائلي. ومع الوقت قد يزيد من خطر النوبات القلبية والسكتات الدماغية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### VLDL_C — VLDL Cholesterol
Source: medlineplus.gov/lab-tests/cholesterol-levels

**About**
- EN: VLDL mainly carries triglycerides in your blood. It is usually estimated from your triglyceride level rather than measured directly.
- AR: ينقل VLDL الدهون الثلاثية في الدم بشكل رئيسي، وعادةً يُقدَّر من مستوى الدهون الثلاثية بدلاً من قياسه مباشرة.

**Low**
- null → shared text.

**High**
- EN: A high VLDL usually goes along with high triglycerides and can be related to the same factors, such as diet, alcohol, excess weight, or poorly controlled diabetes. Your doctor can tell you what it means for you.
- AR: ارتفاع VLDL يصاحب عادةً ارتفاع الدهون الثلاثية، وقد يرتبط بالعوامل نفسها مثل الغذاء أو الكحول أو الوزن الزائد أو السكري غير المنضبط. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### NON_HDL_C — Non-HDL Cholesterol
Source: medlineplus.gov/lab-tests/cholesterol-levels (lists the measure; definition is general)

**About**
- EN: Non-HDL cholesterol is your total cholesterol minus HDL. It includes all the types of cholesterol that can build up in blood vessels.
- AR: الكوليسترول غير HDL هو الكوليسترول الكلي بعد طرح HDL، ويشمل كل أنواع الكوليسترول التي قد تتراكم في الأوعية الدموية.

**Low**
- null → shared text.

**High**
- EN: A high non-HDL cholesterol can be related to the same factors as a high LDL, such as diet, excess weight, smoking, and low physical activity. Your doctor can tell you what it means for you.
- AR: ارتفاع الكوليسترول غير HDL قد يرتبط بالعوامل نفسها التي ترفع LDL، مثل الغذاء والوزن الزائد والتدخين وقلة النشاط البدني. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### CHOL_HDL_RATIO — Total Cholesterol/HDL Ratio
Source: none on MedlinePlus Medical Tests.

**About**
- EN: This ratio divides your total cholesterol by your HDL. A lower ratio is generally better.
- AR: هذه النسبة هي الكوليسترول الكلي مقسوماً على HDL، وانخفاضها يُعتبر أفضل بشكل عام.

**Low**
- null → shared text.

**High**
- EN: A high ratio means your total cholesterol is high compared with your HDL. This can be related to the same factors that raise cholesterol or lower HDL. Your doctor can tell you what it means for you.
- AR: ارتفاع هذه النسبة يعني أن الكوليسترول الكلي مرتفع مقارنة بـ HDL، وقد يرتبط بالعوامل نفسها التي ترفع الكوليسترول أو تخفض HDL. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### LDL_HDL_RATIO — LDL/HDL Ratio
Source: none on MedlinePlus Medical Tests.

**About**
- EN: This ratio divides your LDL by your HDL. A lower ratio is generally better.
- AR: هذه النسبة هي LDL مقسوماً على HDL، وانخفاضها يُعتبر أفضل بشكل عام.

**Low**
- null → shared text.

**High**
- EN: A high ratio means your LDL is high compared with your HDL. This can be related to the same factors that raise LDL or lower HDL. Your doctor can tell you what it means for you.
- AR: ارتفاع هذه النسبة يعني أن LDL مرتفع مقارنة بـ HDL، وقد يرتبط بالعوامل نفسها التي ترفع LDL أو تخفض HDL. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept (applies to both ratios). These are plain arithmetic descriptions with no clinical claim beyond what LDL and HDL already say.

---

## Part 5 — Blood Glucose (5)

### GLUCOSE_FASTING — Fasting Blood Glucose
Source: medlineplus.gov/lab-tests/blood-glucose-test

**About**
- EN: This test measures the sugar (glucose) in your blood after not eating for at least 8 hours. Glucose is your body's main source of energy.
- AR: يقيس هذا الفحص مستوى السكر (الجلوكوز) في الدم بعد الامتناع عن الأكل لمدة 8 ساعات على الأقل. والجلوكوز هو مصدر الطاقة الرئيسي للجسم.

**Low**
- EN: A low blood sugar can be related to not eating for a long time, intense exercise, some medicines (including diabetes medicines), or, less often, other conditions. If you have symptoms such as shaking, sweating, or confusion, seek medical help.
- AR: انخفاض السكر في الدم قد يرتبط بعدم الأكل لفترة طويلة، أو التمارين الشاقة، أو ببعض الأدوية (ومنها أدوية السكري)، وبشكل أقل بحالات أخرى. إذا شعرت بأعراض مثل الرجفة أو التعرّق أو التشوش، فاطلب المساعدة الطبية.

**High**
- EN: A high fasting blood sugar can be related to prediabetes or diabetes. It can also be related to physical stress from illness or surgery, some medicines, or some hormone conditions. Doctors usually confirm with more tests. Your doctor can tell you what it means for you.
- AR: ارتفاع سكر الصائم قد يرتبط بمرحلة ما قبل السكري أو بالسكري، وقد يرتبط أيضاً بالإجهاد البدني الناتج عن المرض أو العمليات الجراحية، أو ببعض الأدوية، أو ببعض حالات الهرمونات. وعادةً يتأكد الأطباء من ذلك بفحوصات إضافية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Kept the symptom line (NIDDK lists shakiness, sweating and confusion and says severe lows need treatment right away). Arabic changed to "مرحلة ما قبل السكري", the term used by the Saudi Ministry of Health.

### GLUCOSE_RANDOM — Random Blood Glucose
Source: medlineplus.gov/lab-tests/blood-glucose-test

**About**
- EN: This test measures the sugar in your blood at any time of day, without fasting. The result can change depending on what and when you last ate.
- AR: يقيس هذا الفحص مستوى السكر في الدم في أي وقت من اليوم دون صيام، وقد تتغير النتيجة حسب نوع آخر وجبة وتوقيتها.

**Low**
- Same as GLUCOSE_FASTING low.

**High**
- EN: A high random blood sugar can be related to a recent meal, physical stress, some medicines, or prediabetes or diabetes. Doctors usually confirm with a fasting test or HbA1c. Your doctor can tell you what it means for you.
- AR: ارتفاع السكر العشوائي قد يرتبط بوجبة حديثة، أو بإجهاد بدني، أو ببعض الأدوية، أو بمرحلة ما قبل السكري أو السكري. وعادةً يتأكد الأطباء بفحص سكر صائم أو فحص HbA1c. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

### GLUCOSE_UNSPECIFIED — Blood Glucose (timing not stated)
Source: medlineplus.gov/lab-tests/blood-glucose-test

**About**
- EN: This test measures the sugar in your blood. Your report does not say whether it was taken after fasting, so it is harder to interpret on its own.
- AR: يقيس هذا الفحص مستوى السكر في الدم. لا يوضح تقريرك ما إذا كان الفحص بعد صيام أم لا، لذلك يصعب تفسير النتيجة وحدها.

**Low**
- Same as GLUCOSE_FASTING low.

**High**
- Same as GLUCOSE_RANDOM high.

### GLUCOSE_POSTPRANDIAL_2H — 2-Hour Blood Glucose
Source: medlineplus.gov/lab-tests/blood-glucose-test

**About**
- EN: This test measures the sugar in your blood about 2 hours after a meal or a sugary drink. It shows how well your body handles sugar after eating.
- AR: يقيس هذا الفحص مستوى السكر في الدم بعد نحو ساعتين من وجبة أو مشروب سكري، ويوضح مدى قدرة الجسم على التعامل مع السكر بعد الأكل.

**Low**
- EN: A low blood sugar a few hours after eating can happen in some people. It can also be related to some medicines (including diabetes medicines) or intense exercise. If you have symptoms such as shaking, sweating, or confusion, seek medical help.
- AR: قد ينخفض السكر في الدم لدى بعض الأشخاص بعد ساعات قليلة من الأكل، وقد يرتبط ذلك أيضاً ببعض الأدوية (ومنها أدوية السكري) أو بالتمارين الشاقة. إذا شعرت بأعراض مثل الرجفة أو التعرّق أو التشوش، فاطلب المساعدة الطبية.

**High**
- EN: A high 2-hour blood sugar can be related to prediabetes or diabetes, as well as physical stress or some medicines. Doctors usually confirm with more tests. Your doctor can tell you what it means for you.
- AR: ارتفاع السكر بعد ساعتين من الأكل قد يرتبط بمرحلة ما قبل السكري أو بالسكري، وكذلك بالإجهاد البدني أو ببعض الأدوية. وعادةً يتأكد الأطباء بفحوصات إضافية. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: low text added. Reactive (after-meal) hypoglycemia exists and is evaluated by a doctor (Mayo Clinic, used as a fact reference only).

### HBA1C — Hemoglobin A1c
Source: medlineplus.gov/lab-tests/hemoglobin-a1c-hba1c-test

**About**
- EN: HbA1c shows your average blood sugar over the past 2 to 3 months by measuring how much sugar is attached to hemoglobin in your red blood cells. You do not need to fast for this test.
- AR: يوضح HbA1c متوسط السكر في الدم خلال الشهرين إلى الثلاثة أشهر الماضية، من خلال قياس كمية السكر المرتبطة بالهيموجلوبين في خلايا الدم الحمراء. ولا يحتاج هذا الفحص إلى صيام.

**Low**
- null → shared text.

**High**
- EN: A high HbA1c means your average blood sugar has been higher than expected over recent months. It is used to check for prediabetes and diabetes, and doctors usually confirm with another test. Anemia, inherited hemoglobin conditions (such as sickle cell or thalassemia trait), kidney or liver conditions, and pregnancy can affect the result. Your doctor can tell you what it means for you.
- AR: ارتفاع HbA1c يعني أن متوسط السكر في الدم كان أعلى من المتوقع خلال الأشهر الماضية. ويُستخدم للكشف عن مرحلة ما قبل السكري والسكري، وعادةً يتأكد الأطباء بفحص آخر. وقد تؤثر على النتيجة الأنيميا، وحالات الهيموجلوبين الوراثية (مثل حمل صفة الخلايا المنجلية أو الثلاسيميا)، وحالات الكلى أو الكبد، والحمل. طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.

> ✅ Verified (2026-10-16): Changed: inherited hemoglobin conditions are now named. Sickle cell carriers in Saudi Arabia are more than twice as common as beta-thalassemia carriers (Saudi Med J). NGSP: some HbA1c methods are affected by hemoglobin variants, and a Saudi study found beta-thalassemia minor gave falsely high HbA1c on one assay.

---

## Review checklist (all panels)

Optional clinician pass: mark each row ✅ / ✏️ / ❌. ✅ in the third column = a research note is written under that entry.

| Panel | Code | Research note | Result |
|-------|------|:--------:|:------:|
| Complete Blood Count | HGB |  | |
| Complete Blood Count | RBC |  | |
| Complete Blood Count | HCT |  | |
| Complete Blood Count | MCV | ✅ | |
| Complete Blood Count | MCH |  | |
| Complete Blood Count | MCHC | ✅ | |
| Complete Blood Count | RDW_CV | ✅ | |
| Complete Blood Count | RDW_SD | ✅ | |
| Complete Blood Count | WBC | ✅ | |
| Complete Blood Count | NEUT_PCT / NEUT_ABS | ✅ | |
| Complete Blood Count | LYMPH_PCT / LYMPH_ABS |  | |
| Complete Blood Count | MONO_PCT / MONO_ABS | ✅ | |
| Complete Blood Count | EOS_PCT / EOS_ABS |  | |
| Complete Blood Count | BASO_PCT / BASO_ABS |  | |
| Complete Blood Count | PLT | ✅ | |
| Complete Blood Count | MPV |  | |
| Complete Blood Count | PDW_CV | ✅ | |
| Complete Blood Count | PCT | ✅ | |
| Liver Function Tests | ALT | ✅ | |
| Liver Function Tests | AST |  | |
| Liver Function Tests | ALP |  | |
| Liver Function Tests | GGT | ✅ | |
| Liver Function Tests | BILIRUBIN_TOTAL | ✅ | |
| Liver Function Tests | BILIRUBIN_DIRECT | ✅ | |
| Liver Function Tests | BILIRUBIN_INDIRECT | ✅ | |
| Liver Function Tests | TOTAL_PROTEIN | ✅ | |
| Liver Function Tests | ALBUMIN |  | |
| Liver Function Tests | GLOBULIN | ✅ | |
| Liver Function Tests | AG_RATIO |  | |
| Liver Function Tests | AST_ALT_RATIO | ✅ | |
| Kidney Function Tests | CREATININE | ✅ | |
| Kidney Function Tests | EGFR | ✅ | |
| Kidney Function Tests | UREA |  | |
| Kidney Function Tests | BUN |  | |
| Kidney Function Tests | URIC_ACID |  | |
| Kidney Function Tests | SODIUM |  | |
| Kidney Function Tests | POTASSIUM | ✅ | |
| Kidney Function Tests | CHLORIDE |  | |
| Kidney Function Tests | BICARBONATE |  | |
| Kidney Function Tests | CALCIUM | ✅ | |
| Kidney Function Tests | PHOSPHORUS |  | |
| Kidney Function Tests | UREA_CREATININE_RATIO | ✅ | |
| Kidney Function Tests | BUN_CREATININE_RATIO |  | |
| Lipid Profile | TOTAL_CHOLESTEROL | ✅ | |
| Lipid Profile | TRIGLYCERIDES | ✅ | |
| Lipid Profile | HDL_C | ✅ | |
| Lipid Profile | LDL_C |  | |
| Lipid Profile | VLDL_C |  | |
| Lipid Profile | NON_HDL_C |  | |
| Lipid Profile | CHOL_HDL_RATIO |  | |
| Lipid Profile | LDL_HDL_RATIO | ✅ | |
| Blood Glucose | GLUCOSE_FASTING | ✅ | |
| Blood Glucose | GLUCOSE_RANDOM |  | |
| Blood Glucose | GLUCOSE_UNSPECIFIED |  | |
| Blood Glucose | GLUCOSE_POSTPRANDIAL_2H | ✅ | |
| Blood Glucose | HBA1C | ✅ | |
| CBC | % vs absolute sentence (differential) | ✅ | |
| All | Shared texts (top of document) | | |

## Sources (MedlinePlus Medical Tests, public domain, paraphrased)

- [MedlinePlus copyright and attribution](https://medlineplus.gov/copyright.html)
- CBC: [Hemoglobin](https://medlineplus.gov/lab-tests/hemoglobin-test/), [RBC Count](https://medlineplus.gov/lab-tests/red-blood-cell-rbc-count/), [Hematocrit](https://medlineplus.gov/lab-tests/hematocrit-test/), [RBC Indices](https://medlineplus.gov/lab-tests/red-blood-cell-rbc-indices/), [RDW](https://medlineplus.gov/lab-tests/rdw-red-cell-distribution-width/), [WBC](https://medlineplus.gov/lab-tests/white-blood-count-wbc/), [Blood Differential](https://medlineplus.gov/lab-tests/blood-differential/), [Platelet Tests](https://medlineplus.gov/lab-tests/platelet-tests/), [MPV](https://medlineplus.gov/lab-tests/mpv-blood-test/)
- LFT: [Liver Function Tests](https://medlineplus.gov/lab-tests/liver-function-tests/), [ALT](https://medlineplus.gov/lab-tests/alt-blood-test/), [AST](https://medlineplus.gov/lab-tests/ast-test/), [ALP](https://medlineplus.gov/lab-tests/alkaline-phosphatase/), [GGT](https://medlineplus.gov/lab-tests/gamma-glutamyl-transferase-ggt-test/), [Bilirubin](https://medlineplus.gov/lab-tests/bilirubin-blood-test/), [Albumin](https://medlineplus.gov/lab-tests/albumin-blood-test/), [Total Protein and A/G Ratio](https://medlineplus.gov/lab-tests/total-protein-and-albumin-globulin-a-g-ratio/)
- KFT: [Creatinine](https://medlineplus.gov/lab-tests/creatinine-test/), [eGFR](https://medlineplus.gov/lab-tests/glomerular-filtration-rate-gfr-test/), [BUN](https://medlineplus.gov/lab-tests/bun-blood-urea-nitrogen/), [Uric Acid](https://medlineplus.gov/lab-tests/uric-acid-test/), [Electrolyte Panel](https://medlineplus.gov/lab-tests/electrolyte-panel/), [Sodium](https://medlineplus.gov/lab-tests/sodium-blood-test/), [Potassium](https://medlineplus.gov/lab-tests/potassium-blood-test/), [Chloride](https://medlineplus.gov/lab-tests/chloride-blood-test/), [CO2 (Bicarbonate)](https://medlineplus.gov/lab-tests/carbon-dioxide-co2-in-blood/), [Calcium](https://medlineplus.gov/lab-tests/calcium-blood-test/), [Phosphate](https://medlineplus.gov/lab-tests/phosphate-in-blood/)
- Lipids: [Cholesterol Levels](https://medlineplus.gov/lab-tests/cholesterol-levels/), [Triglycerides (health topic)](https://medlineplus.gov/triglycerides.html)
- Glucose: [Blood Glucose Test](https://medlineplus.gov/lab-tests/blood-glucose-test/), [HbA1c](https://medlineplus.gov/lab-tests/hemoglobin-a1c-hba1c-test/)

## Sources used for verification (2026-10-16)

- [MedlinePlus copyright](https://medlineplus.gov/copyright.html): health topic summaries and medical test pages are public domain.
- [Hemoglobinopathies in Saudi Arabia — Saudi Med J](https://smj.org.sa/node/2039); [HbA1c and hemoglobinopathies — Saudi Med J 2001](https://smj.org.sa/node/7499); [NGSP HbA1c assay interferences](https://ngsp.org/interf.asp)
- [Isolated benign neutropenia in healthy Saudis — Int J Health Sci (Qassim)](https://ijhs.qu.edu.sa/index.php/journal/article/view/8346)
- [Gilbert syndrome — Newcastle Hospitals NHS](https://newcastle-hospitals.nhs.uk/?p=11879); [Gilbert's syndrome and Ramadan — J Clin Gastroenterol 1994](https://vivo.weill.cornell.edu/display/pubid7963357)
- [MASLD burden in Saudi Arabia — Saudi J Gastroenterol 2024](https://doaj.org/article/1ad1b14b02c94d22b45628ef2d35674f); [Elevated liver enzymes — Cleveland Clinic](https://my.clevelandclinic.org/health/symptoms/17679-elevated-liver-enzymes); [GGT test — Cleveland Clinic](https://my.clevelandclinic.org/health/diagnostics/22055-gamma-glutamyl-transferase-ggt-test)
- [Familial hypercholesterolemia in Saudi Arabia — Front Med 2021](https://www.frontiersin.org/articles/10.3389/fmed.2021.694668/pdf); [Very high HDL and mortality — meta-analysis](https://nutrition-evidence.com/article/503877/association-between-very-high-hdl-c-levels-and-mortality-a-systematic-review-and-meta-analysis)
- [RDW-CV vs RDW-SD — The Blood Project](https://www.thebloodproject.com/red-cell-distribution-width-rdw-2/); [High MCHC artifacts — CAP Today](https://www.captodayonline.com/qa-column-0814/); [Absolute vs percentage counts — Pathology Student](https://www.pathologystudent.com/why-you-need-to-look-at-absolute-numbers-not-just-percentages-of-white-cells/); [Monocytosis — The Blood Project](https://www.thebloodproject.com/understanding-monocytosis/); [Reactive thrombocytosis — GPnotebook](https://gpnotebook.com/en-IE/pages/uncategorised/reactive-thrombocythaemia); [PDW reference ranges — Clin Chem Lab Med](https://www.degruyterbrill.com/document/doi/10.1515/CCLM.2010.035/html)
- [Creatine and eGFR case report — Newcastle University](https://apps-eprint4-l.ncl.ac.uk/74849); [Race-free eGFR — ADLM](https://myadlm.org/cln/articles/2022/april/making-the-switch-to-race-free-gfr-estimates); [NKF letter on CKD-EPI 2021](https://kidney.org/sites/default/files/healthcare_professional_letter-standardizing_to_the_race-free_2021_ckd-epi_egfr_equation_1.pdf)
- [Pseudohyperkalemia in the ED — West J Emerg Med](https://westjem.com/articles/hyperkalemia-or-not-a-diagnostic-pitfall-in-the-emergency-department.html); [Hypercalcaemia causes — GPnotebook](https://gpnotebook.com/pages/diabetes-and-endocrinology/hypercalcaemia/aetiology-of-hypercalcaemia); [BUN/creatinine ratio — Superpower guide](https://superpower.com/guides/kidney-function-testing/buncreatinine-ratio)
- [High blood protein — Cleveland Clinic](https://my.clevelandclinic.org/health/symptoms/21025-high-blood-protein-hyperproteinemia); [Globulin test — Cleveland Clinic](https://my.clevelandclinic.org/health/diagnostics/22365-globulin-blood-test); [De Ritis ratio review — Cureus 2024](https://assets.cureus.com/uploads/review_article/pdf/273830/20240713-12004-5fws5b.pdf)
- [Low blood glucose — NIDDK](https://www.niddk.nih.gov/health-information/diabetes/overview/preventing-problems/low-blood-glucose-hypoglycemia); [Reactive hypoglycemia — Mayo Clinic](https://www.mayoclinic.org/healthy-lifestyle/nutrition-and-healthy-eating/expert-answers/doughnuts/faq-20057778); [ما قبل السكري — وزارة الصحة](https://www.moh.gov.sa/en/healthawareness/educationalcontent/diseases/diabetic/pages/pre-diabetes.aspx)
