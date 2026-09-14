package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import com.repocare.backend.report.extraction.*;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class CbcMeasurementGroupPipelineTests {
    @Test void bothGroupsSurviveProductionRegistryWithCorrectCodes() {
        var page = MeasurementGroupFixture.page(false,1,TextGranularity.TOKEN,"Neutrophils","Lymphocytes","Monocytes","Eosinophils","Basophils","Segmented","Band");
        var result = structure(page);
        for (String stem : List.of("NEUT","LYMPH","MONO","EOS","BASO")) {
            assertThat(find(result,stem+"_PCT").value()).isEqualByComparingTo("52");
            assertThat(find(result,stem+"_PCT").referenceMin()).isEqualByComparingTo("20");
            assertThat(find(result,stem+"_ABS").value()).isEqualByComparingTo("3.2");
            assertThat(find(result,stem+"_ABS").referenceMin()).isEqualByComparingTo("4");
        }
        assertThat(result.biomarkers()).noneMatch(b -> b.code().equals("SEGMENTED") || b.code().equals("BAND"));
        assertThat(find(result,"MPV").value()).isNull();
    }
    @Test void reorderedGroupsUseHeadersRatherThanOrdinal() {
        var result = structure(MeasurementGroupFixture.page(true,.7,TextGranularity.FRAGMENT,"Neutrophils","Lymphocytes","Monocytes"));
        assertThat(find(result,"NEUT_ABS").value()).isEqualByComparingTo("3.2");
        assertThat(find(result,"NEUT_PCT").value()).isEqualByComparingTo("52");
    }
    @Test void pctColonCandidateSurvivesProductionParser() {
        var result = structure(new ExtractedPage(1,"COMPLETE BLOOD COUNT\nHGB 12 g/dL 10-15\nWBC 6 10^3/uL 4-10\nPLT 240 10^3/uL 150-400\n• PCT : 0.18 % 0.1-0.3\nRDWsd 36 % 30-50"));
        assertThat(find(result,"PCT").value()).isEqualByComparingTo("0.18");
        assertThat(find(result,"PCT").referenceMin()).isEqualByComparingTo("0.1");
        assertThat(find(result,"RDW_SD").value()).isNull();
    }
    @Test void missingPctUnitIsNeverInvented() {
        var result = structure(new ExtractedPage(1,"COMPLETE BLOOD COUNT\nHGB 12 g/dL 10-15\nWBC 6 10^3/uL 4-10\nPLT 240 10^3/uL 150-400\nPCT (Plateletcrit) 0.18 0.1-0.3"));
        assertThat(find(result,"PCT").value()).isNull();
    }
    @Test void unsupportedHeaderUnitsDoNotCreateAbsoluteMeasurements() {
        var page=MeasurementGroupFixture.page(false,1,TextGranularity.TOKEN,"Neutrophils","Lymphocytes","Monocytes");
        var changed=page.layout().elements().stream().map(e->e.text().equals("K/u")
            ? new PositionedText(e.id(),"mg/dL",e.boundingBox(),e.granularity(),e.confidence(),e.sourceGroupId()):e).toList();
        var result=structure(new ExtractedPage(1,page.text(),new PageLayout(changed)));
        assertThat(find(result,"NEUT_ABS").value()).isNull();
        assertThat(find(result,"NEUT_PCT").value()).isEqualByComparingTo("52");
    }
    @Test void pctOutsideDetectedCbcDoesNotCreateAMedicalCandidate() {
        var n=new MedicalReportTextNormalizer().normalize(new ExtractedDocument("PCT : 0.18 % 0.1-0.3",List.of(new ExtractedPage(1,"PCT : 0.18 % 0.1-0.3")),ExtractionSource.OCR,"synthetic",null));
        assertThat(PanelParserRegistry.v1Default().parseDetectedPanels(n,new PanelDetector().detect(n))).isEmpty();
    }
    @Test void inlineReferenceGroupsSurviveCbcSemanticMapping() {
        var result=structure(MeasurementGroupFixture.inlineReferencePage(1,
                "Neutrophils","Lymphocytes","Monocytes","Eosinophils","Basophils","Segmented"));
        for(String stem:List.of("NEUT","LYMPH","MONO","EOS","BASO")){
            assertThat(find(result,stem+"_PCT").value()).isEqualByComparingTo("54.7");
            assertThat(find(result,stem+"_PCT").referenceMin()).isEqualByComparingTo("40.0");
            assertThat(find(result,stem+"_ABS").value()).isEqualByComparingTo("3.391");
            assertThat(find(result,stem+"_ABS").referenceMax()).isEqualByComparingTo("7.000");
        }
        assertThat(result.biomarkers()).noneMatch(value->value.code().equals("SEGMENTED"));
    }
    @Test void headerlessParenthesizedCoreRowsReachCanonicalCbcMeasurements() {
        var e=new java.util.ArrayList<PositionedText>();
        addParenthesized(e,"HGB","12.2","g/dL","11.7","16.0",.20);
        addParenthesized(e,"Platelet Count","364","x10^3/uL","150","450",.24);
        addParenthesized(e,"WBCs - Total","6.2","x10^3/uL","3.6","10.7",.28);
        addParenthesized(e,"PCT","0.342","%","0.220","0.400",.32);
        addParenthesized(e,"RBC Count","5.1","x10^6/uL","3.8","5.2",.36);
        addParenthesized(e,"MPV","9.4","fL","7.4","10.4",.40);
        addParenthesized(e,"PDW","11.2","%","9.8","16.0",.44);
        e.add(new PositionedText("chart","100",new BoundingBox(.84,.28,.88,.292),TextGranularity.TOKEN,null,null));
        var result=structure(new ExtractedPage(1,"COMPLETE BLOOD COUNT\nHGB 12.2 g/dL (11.7 16.0)\n"
                + "Platelet Count 364 x10^3/uL (150 450)\nWBCs - Total 6.2 x10^3/uL (3.6 10.7)\n"
                + "PCT 0.342 % (0.220 0.400)\nRBC Count 5.1 x10^6/uL (3.8 5.2)\n"
                + "MPV 9.4 fL (7.4 10.4)\nPDW 11.2 % (9.8 16.0)",new PageLayout(e)));
        assertThat(find(result,"HGB").value()).isEqualByComparingTo("12.2");
        assertThat(find(result,"HGB").referenceMin()).isEqualByComparingTo("11.7");
        assertThat(find(result,"PLT").value()).isEqualByComparingTo("364");
        assertThat(find(result,"WBC").value()).isEqualByComparingTo("6.2");
        assertThat(find(result,"WBC").referenceMax()).isEqualByComparingTo("10.7");
        assertThat(find(result,"PCT").value()).isEqualByComparingTo("0.342");
        assertThat(find(result,"RBC").value()).isEqualByComparingTo("5.1");
        assertThat(find(result,"MPV").value()).isEqualByComparingTo("9.4");
        assertThat(find(result,"PDW_CV").value()).isEqualByComparingTo("11.2");
    }
    private void addParenthesized(java.util.List<PositionedText> e,String label,String value,String unit,String min,String max,double y){
        String[] text={label,":",value,unit,"("+min,max,")"};double[] x={.05,.21,.27,.34,.47,.59,.67};double[] w={.13,.008,.035,.09,.055,.045,.01};
        for(int i=0;i<text.length;i++)e.add(new PositionedText("core"+e.size(),text[i],new BoundingBox(x[i],y,x[i]+w[i],y+.012),TextGranularity.TOKEN,null,null));
    }
    private StructuredReportResult structure(ExtractedPage page) {
        var n = new MedicalReportTextNormalizer().normalize(new ExtractedDocument(page.text(),List.of(page),ExtractionSource.OCR,"synthetic",null));
        var d = new PanelDetector().detect(n);
        return new StructuredReportPipeline().structure(PanelParserRegistry.v1Default().parseDetectedPanels(n,d),d.detectedPanelTypes(),new DemographicContext(null,null));
    }
    private StructuredBiomarker find(StructuredReportResult result,String code) {
        return result.biomarkers().stream().filter(b -> b.code().equals(code)).findFirst().orElseThrow();
    }
}
