package com.repocare.backend.report.parsing;
import static org.assertj.core.api.Assertions.assertThat;
import com.repocare.backend.report.extraction.*;
import com.repocare.backend.report.rules.*;
import com.repocare.backend.report.structured.*;
import com.repocare.backend.firebase.document.*;
import java.util.*;
import org.junit.jupiter.api.Test;
class CbcHeaderFamilyTests {
 private StructuredReportResult structure(ExtractedPage p){
  var n=new MedicalReportTextNormalizer().normalize(new ExtractedDocument(p.text(),List.of(p),ExtractionSource.OCR,"synthetic",null));
  var rows=new ReportRowExtractor(new BiomarkerCatalog()).extract(n,DetectedReportType.CBC);
  return new StructuredReportPipeline().structure(rows.stream().map(ParsedRow::candidate).toList(),Set.of(DetectedReportType.CBC),new DemographicContext(null,null));
 }
 private StructuredBiomarker get(StructuredReportResult r,String c){return r.biomarkers().stream().filter(b->b.code().equals(c)).findFirst().orElseThrow();}
 @Test void genericCountLabelsResolve(){
  for(String label:List.of("RBCs Count","Red cell count")) assertThat(get(structure(new ExtractedPage(1,label+" 4.7 M/cmm 4-6")),"RBC").value()).isEqualByComparingTo("4.7");
  for(String label:List.of("White cell count","Total Leucocytic Count")) assertThat(get(structure(new ExtractedPage(1,label+" 8,200 /cmm 4,000-12,000")),"WBC").value()).isEqualByComparingTo("8.2");
 }
 @Test void explicitMillionsNeverReceiveRawCountScaling(){
  for(String u:List.of("Millions / cmm","M/cmm","10^6/cmm")){
   var b=get(structure(new ExtractedPage(1,"RBC 4.7 "+u+" 4-6")),"RBC");assertThat(b.value()).isEqualByComparingTo("4.7");assertThat(b.referenceMin()).isEqualByComparingTo("4");
  }
 }
 @Test void explicitThousandsAndExponentCountsKeepMagnitude(){
  for(String u:List.of("Thousands / cmm","10^3/cmm","x10^9/L","10^3/µL")){
   var b=get(structure(new ExtractedPage(1,"Platelet Count 230 "+u+" 150-400")),"PLT");assertThat(b.value()).isEqualByComparingTo("230");assertThat(b.referenceMin()).isEqualByComparingTo("150");
  }
 }
 @Test void bareRawCountScalesPatientAndReferenceTogether(){
  var b=get(structure(new ExtractedPage(1,"WBC 8,200 /cmm 4,000-12,000")),"WBC");assertThat(b.value()).isEqualByComparingTo("8.2");assertThat(b.referenceMin()).isEqualByComparingTo("4");assertThat(b.referenceMax()).isEqualByComparingTo("12");
 }
 @Test void percentNormalizationDoesNotBypassCanonicalValidation(){
  var r=structure(new ExtractedPage(1,"HCT 41 Vol% 39-50\nMCHC 34 % 31-37\nRDW_SD 40 % 30-50\nRDW 13 % 11-15\nStaff 2\nSegmented 40"));
  assertThat(get(r,"HCT").value()).isEqualByComparingTo("41");assertThat(get(r,"RDW_CV").value()).isEqualByComparingTo("13");
  for(String c:List.of("MCHC","RDW_SD","NEUT_PCT","NEUT_ABS","LYMPH_ABS","MPV"))assertThat(get(r,c).value()).isNull();
 }
 @Test void bareRdwWithoutPercentDoesNotChooseSubtype(){
  for(String u:List.of("fL","","mg/dL"))assertThat(get(structure(new ExtractedPage(1,"RDW 13 "+u+" 11-15")),"RDW_CV").value()).isNull();
 }
 @Test void asymmetricPercentReferenceRemainsAbsentAsReportEvidence(){
  var p=HeaderFamilyFixture.page(false,1,"Neutrophils","Lymphocytes","Monocytes");var r=structure(p);
  assertThat(get(r,"NEUT_PCT").value()).isEqualByComparingTo("42");assertThat(get(r,"NEUT_PCT").referenceSource()).isNotEqualTo(ReferenceSource.REPORT);
  assertThat(get(r,"NEUT_ABS").value()).isEqualByComparingTo("2.1");assertThat(get(r,"NEUT_ABS").referenceMin()).isEqualByComparingTo("1");
 }
 @Test void hierarchicalAbsoluteCcmHasContextualRawCountConversion(){
  var r=structure(HeaderFamilyFixture.page(true,1,"Neutrophils","Lymphocytes","Monocytes","Staff","Segmented"));
  assertThat(get(r,"NEUT_ABS").value()).isEqualByComparingTo("2.1");assertThat(get(r,"NEUT_ABS").referenceMin()).isEqualByComparingTo("1");assertThat(get(r,"NEUT_ABS").referenceMax()).isEqualByComparingTo("5");
  assertThat(get(r,"NEUT_PCT").value()).isEqualByComparingTo("42");assertThat(r.biomarkers()).hasSize(23);
 }
 @Test void ccmWithoutStructuralAbsoluteHeaderRemainsUnsupported(){
  var r=structure(new ExtractedPage(1,"Absolute Neutrophils Count 2100 /ccm 1000-5000"));assertThat(get(r,"NEUT_ABS").value()).isNull();
 }
}
