package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.List;
import org.junit.jupiter.api.Test;

class MeasurementGroupLayoutTests {
    private final LogicalLabRowReconstructor reconstructor = new LogicalLabRowReconstructor();
    @Test void reconstructsIndependentResultsReferencesAndFlags() {
        var rows = multi(MeasurementGroupFixture.page(false, 1, TextGranularity.TOKEN, "Test Alpha", "اختبار تجريبي"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).resultText()).isEmpty();
        var groups = rows.get(0).measurementGroups();
        assertThat(groups).hasSize(2);
        assertThat(groups.get(0).resultText()).isEqualTo("52");
        assertThat(groups.get(0).referenceText()).isEqualTo("20-50");
        assertThat(groups.get(0).unitText()).isEqualTo("%");
        assertThat(groups.get(0).interpretationText()).isEqualTo("H");
        assertThat(groups.get(1).resultText()).isEqualTo("3.2");
        assertThat(groups.get(1).referenceText()).isEqualTo("4-6");
        assertThat(groups.get(1).interpretationText()).isEqualTo("L");
        assertThat(groups.get(1).headerSourceIds()).isNotEmpty();
        assertThat(rows.get(1).measurementGroups().get(0).interpretationText()).isEmpty();
        assertThat(rows.get(1).measurementGroups().get(1).interpretationText()).isEqualTo("L");
    }
    @Test void reorderedScaledFragmentEvidenceKeepsHeaderOwnership() {
        var rows = multi(MeasurementGroupFixture.page(true, .65, TextGranularity.FRAGMENT, "Test Alpha", "Test Beta"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).measurementGroups().get(0).headerText()).startsWith("Absolute K/u");
        assertThat(rows.get(0).measurementGroups().get(1).headerText()).startsWith("Relative %");
    }
    @Test void noHeaderDoesNotGuessMultipleGroups() {
        var page = MeasurementGroupFixture.page(false, 1, TextGranularity.TOKEN, "Test Alpha", "Test Beta");
        assertThat(multi(new ExtractedPage(1, page.text(), new PageLayout(page.layout().elements().subList(6, page.layout().elements().size()))))).isEmpty();
    }
    @Test void oneRecordDoesNotEstablishRepeatedAlignment() {
        assertThat(multi(MeasurementGroupFixture.page(false, 1, TextGranularity.TOKEN, "Test Alpha"))).isEmpty();
    }
    @Test void straddlingColumnBoundaryIsRejected() {
        var page = MeasurementGroupFixture.page(false, 1, TextGranularity.TOKEN, "Test Alpha", "Test Beta");
        var evidence = new java.util.ArrayList<>(page.layout().elements());
        evidence.add(new PositionedText("overlap", "7", new BoundingBox(.39,.15,.46,.162), TextGranularity.TOKEN,null,null));
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)))).isEmpty();
    }
    @Test void legacyConstructorHasNoGroups() {
        var row = new LogicalLabRow("r",1,"s",1,"Alpha","1","%","","0-2",java.util.Map.of(),LogicalLabRow.AssociationStatus.RELIABLE,List.of());
        assertThat(row.measurementGroups()).isEmpty();
        assertThat(row.resultText()).isEqualTo("1");
    }
    @Test void overlappingTokenAndLineEvidenceDoesNotDuplicateGroups() {
        var page = MeasurementGroupFixture.page(false,1,TextGranularity.TOKEN,"Test Alpha","Test Beta");
        var evidence = new java.util.ArrayList<>(page.layout().elements());
        for (var token : page.layout().elements()) {
            evidence.add(new PositionedText("line-"+token.id(),token.text(),token.boundingBox(),TextGranularity.LINE,null,null));
        }
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)))).hasSize(2);
    }
    @Test void groupEvidenceIsDefensivelyCopied() {
        var ids = new java.util.ArrayList<>(List.of("a"));
        var sources = new java.util.EnumMap<LogicalLabRow.Role,List<String>>(LogicalLabRow.Role.class);
        sources.put(LogicalLabRow.Role.RESULT,ids);
        var group = new LogicalMeasurementGroup("1","%","","0-2","Value %",ids,new BoundingBox(0,0,1,1),sources);
        ids.clear(); sources.clear();
        assertThat(group.headerSourceIds()).containsExactly("a");
        assertThat(group.sourceIdsByRole().get(LogicalLabRow.Role.RESULT)).containsExactly("a");
    }
    @Test void interveningSectionHeadingStopsHeaderInheritance() {
        var page=MeasurementGroupFixture.page(false,1,TextGranularity.TOKEN,"Test Alpha","Test Beta","Test Gamma","Test Delta");
        var evidence=new java.util.ArrayList<>(page.layout().elements());
        evidence.add(new PositionedText("section","Another Section",new BoundingBox(.04,.214,.20,.220),TextGranularity.TOKEN,null,null));
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence))))
            .extracting(LogicalLabRow::labelRegionText).containsExactly("Test Alpha","Test Beta");
    }
    @Test void singleMeasurementRowsRemainAvailableOutsideTheNewTable() {
        var page = MeasurementGroupFixture.page(false,1,TextGranularity.FRAGMENT,"Test Alpha","Test Beta");
        var evidence = new java.util.ArrayList<>(page.layout().elements());
        String[] texts={"Test Gamma","7","%","0-10","Test Delta","8","%","0-10"};
        double[] xs={.04,.35,.50,.70};
        String[] headings={"Test Name","Result","Unit","Reference"};
        for(int i=0;i<headings.length;i++) evidence.add(new PositionedText("heading"+i,headings[i],
            new BoundingBox(xs[i],.61,xs[i]+.10,.622),TextGranularity.FRAGMENT,null,null));
        for(int i=0;i<texts.length;i++) evidence.add(new PositionedText("single"+i,texts[i],
            new BoundingBox(xs[i%4],.65+(i/4)*.04,xs[i%4]+.10,.662+(i/4)*.04),TextGranularity.FRAGMENT,null,null));
        var rows = reconstructor.reconstruct(new ExtractedPage(1,page.text(),new PageLayout(evidence)));
        assertThat(rows).anyMatch(r->r.measurementGroups().isEmpty() && r.labelRegionText().equals("Test Gamma") && r.resultText().equals("7"));
    }
    @Test void inlineReferenceGroupsUseHeaderOwnedUnitsAndIndependentRanges() {
        var rows=multi(inlinePage(1,false));
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).measurementGroups()).hasSize(2).satisfies(groups->{
            assertThat(groups.get(0).headerText()).isEqualTo("Relative Count %");
            assertThat(groups.get(0).resultText()).isEqualTo("54.7");
            assertThat(groups.get(0).unitText()).isEqualTo("%");
            assertThat(groups.get(0).referenceText()).isEqualTo("40.0-75.0");
            assertThat(groups.get(1).headerText()).isEqualTo("Absolute Count x10^3/uL");
            assertThat(groups.get(1).resultText()).isEqualTo("3.391");
            assertThat(groups.get(1).unitText()).isEqualTo("x10^3/uL");
            assertThat(groups.get(1).referenceText()).isEqualTo("1.800-7.000");
        });
    }
    @Test void inlineGroupsPreserveExplicitZeroAndIndependentFlags() {
        var groups=multi(inlinePage(1,false)).get(1).measurementGroups();
        assertThat(groups.get(0).resultText()).isEqualTo("0.0");
        assertThat(groups.get(0).interpretationText()).isEqualTo("L");
        assertThat(groups.get(1).resultText()).isEqualTo("0.000");
        assertThat(groups.get(1).interpretationText()).isEmpty();
    }
    @Test void inlineHeaderBandsScaleWithoutFixedPageCoordinates() {
        assertThat(multi(inlinePage(.61,true))).hasSize(3)
                .allSatisfy(row->assertThat(row.measurementGroups()).hasSize(2));
    }
    @Test void inlineGroupWithoutHeaderDoesNotGuessFromNumericOrder() {
        var page=inlinePage(1,false);var evidence=new java.util.ArrayList<>(page.layout().elements());
        evidence.removeIf(e->e.boundingBox().top()<.12);
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)))).isEmpty();
    }
    @Test void overlappingInlineReferenceOwnershipIsRejected() {
        var page=inlinePage(1,false);var evidence=new java.util.ArrayList<>(page.layout().elements());
        evidence.add(g("ambiguous","99",.45,.16,.08,1));
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)))).isEmpty();
    }
    @Test void distantChartTicksDoNotEnterInlineGroups() {
        var page=inlinePage(1,false);var evidence=new java.util.ArrayList<>(page.layout().elements());
        for(int i=0;i<3;i++){double y=.16+i*.04;evidence.add(g("tick"+i,"100",.83,y,.03,1));evidence.add(g("chart-unit"+i,"FL",.90,y,.02,1));}
        var rows=multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)));
        assertThat(rows).hasSize(3).allSatisfy(row->row.measurementGroups().forEach(group->{
            assertThat(group.referenceText()).doesNotContain("100");
            assertThat(group.sourceIdsByRole().values().stream().flatMap(List::stream)).noneMatch(id->id.startsWith("tick")||id.startsWith("chart"));
        }));
    }
    @Test void inlineReferenceGroupsStopAtAnInterveningSection() {
        var page=inlinePage(1,false);var evidence=new java.util.ArrayList<>(page.layout().elements());
        evidence.add(g("new-section","Another Section",.04,.224,.18,1));
        assertThat(multi(new ExtractedPage(1,page.text(),new PageLayout(evidence))))
                .extracting(LogicalLabRow::labelRegionText).containsExactly("Test Alpha","Test Beta");
    }
    @Test void unknownPreResultPunctuationDoesNotDiscardOtherwiseOwnedGroups() {
        var page=inlinePage(1,false);var evidence=new java.util.ArrayList<>(page.layout().elements());
        evidence.removeIf(e -> java.util.Set.of("rel-result2", "rel-open2", "rel-max2", "rel-close2").contains(e.id()));
        evidence.add(new PositionedText("coarse-relative", ": ? 45.3",
                new BoundingBox(.218,.24,.301,.252),TextGranularity.LINE,null,null));
        evidence.add(g("separate-rel-open", "(", .320, .24, .010, 1));
        evidence.add(g("separate-rel-min", "20.0", .334, .24, .036, 1));
        evidence.add(g("separate-rel-max", "45.0", .392, .24, .042, 1));
        evidence.add(g("separate-rel-close", ")", .439, .24, .008, 1));
        var rows=multi(new ExtractedPage(1,page.text(),new PageLayout(evidence)));
        assertThat(rows).hasSize(3);
        var groups=rows.get(2).measurementGroups();
        assertThat(groups.get(0).resultText()).isEqualTo("45.3");
        assertThat(groups.get(0).referenceText()).isEqualTo("20.0-45.0");
        assertThat(groups.get(0).interpretationText()).isEmpty();
        assertThat(groups.get(1).resultText()).isEqualTo("2.809");
        assertThat(groups.get(1).referenceText()).isEqualTo("1.000-4.300");
    }
    @Test void speculativeAnchorCannotConsumeACompleteLaterInlineRecord() {
        var page=fullInlinePageWithSpeculativeAnchor();
        var rows=multi(page);
        assertThat(rows).extracting(LogicalLabRow::labelRegionText)
                .containsExactly("Neutrophils","Lymphocytes","Monocytes","Eosinophils","Basophils");
        var lymph=rows.get(1);
        assertThat(lymph.measurementGroups()).hasSize(2).satisfies(groups->{
            assertThat(groups.get(0).resultText()).isEqualTo("45.3");
            assertThat(groups.get(0).unitText()).isEqualTo("%");
            assertThat(groups.get(0).referenceText()).isEqualTo("20.0-45.0");
            assertThat(groups.get(0).interpretationText()).isEmpty();
            assertThat(groups.get(1).resultText()).isEqualTo("2.809");
            assertThat(groups.get(1).unitText()).isEqualTo("x10^3/uL");
            assertThat(groups.get(1).referenceText()).isEqualTo("1.000-4.300");
            assertThat(groups.get(1).interpretationText()).isEmpty();
        });
    }
    private ExtractedPage fullInlinePageWithSpeculativeAnchor(){
        var e=new java.util.ArrayList<PositionedText>();
        e.add(g("section-full","Differential",.05,.10,.13,1));
        e.add(g("relative-full","Relative",.30,.10,.06,1));e.add(g("relative-count-full","Count",.37,.10,.05,1));e.add(g("percent-full","%",.43,.10,.02,1));
        e.add(g("absolute-full","Absolute",.50,.10,.07,1));e.add(g("absolute-count-full","Count",.58,.10,.05,1));e.add(g("x10-full","x10^3/uL",.64,.10,.09,1));
        String[][] values={{"Neutrophils","54.7","40.0","75.0","3.391","1.800","7.000"},
                {"Lymphocytes","45.3","20.0","45.0","2.809","1.000","4.300"},
                {"Monocytes","0.0","2.0","8.0","0.000","0.000","0.800"},
                {"Eosinophils","0.0","2.0","6.0","0.000","0.000","0.500"},
                {"Basophils","0.0","0.0","1.0","0.000","0.000","0.200"}};
        for(int i=0;i<values.length;i++){
            double y=.16+i*.04,absoluteY=i==1?y+.004:y;String[]v=values[i];
            e.add(g("full-label"+i,v[0],.05,y,.13,1));e.add(g("full-colon"+i,":",.21,y,.01,1));
            if(i==1)e.add(new PositionedText("speculative-anchor",":",new BoundingBox(.205,y-.0035,.215,y+.0045),TextGranularity.TOKEN,null,null));
            e.add(i==1?new PositionedText("full-rel-result1",": ? 45.3",new BoundingBox(.218,y,.301,y+.012),TextGranularity.LINE,null,null):g("full-rel-result"+i,v[1],.27,y,.035,1));
            e.add(g("full-rel-open"+i,"("+v[2],.32,y,.05,1));e.add(g("full-rel-max"+i,v[3],.39,y,.045,1));e.add(g("full-rel-close"+i,")",.445,y,.01,1));
            e.add(g("full-abs-result"+i,v[4],.50,absoluteY,.045,1));e.add(g("full-abs-open"+i,"("+v[5],.56,absoluteY,.055,1));e.add(g("full-abs-max"+i,v[6],.63,absoluteY,.055,1));e.add(g("full-abs-close"+i,")",.70,absoluteY,.01,1));
        }
        return new ExtractedPage(1,"synthetic",new PageLayout(e));
    }
    private ExtractedPage inlinePage(double scale,boolean reverseInput){
        var e=new java.util.ArrayList<PositionedText>();
        e.add(g("section","Differential",.05,.10,.13,scale));
        e.add(g("relative","Relative",.30,.10,.06,scale));e.add(g("relative-count","Count",.37,.10,.05,scale));e.add(g("percent","%",.43,.10,.02,scale));
        e.add(g("absolute","Absolute",.50,.10,.07,scale));e.add(g("absolute-count","Count",.58,.10,.05,scale));e.add(g("x10","x10^3/uL",.64,.10,.09,scale));
        e.add(g("chart-heading","Chart",.84,.10,.05,scale));
        String[][] values={{"Test Alpha","54.7","40.0","75.0","3.391","1.800","7.000"},{"Test Beta","0.0","2.0","8.0","0.000","0.000","0.800"},{"Test Gamma","45.3","20.0","45.0","2.809","1.000","4.300"}};
        for(int i=0;i<values.length;i++){double y=.16+i*.04;String[]v=values[i];e.add(g("label"+i,v[0],.05,y,.13,scale));e.add(g("colon"+i,":",.21,y,.01,scale));if(i==1)e.add(g("flag"+i,"L",.25,y,.01,scale));e.add(g("rel-result"+i,v[1],.27,y,.035,scale));e.add(g("rel-open"+i,"("+v[2],.32,y,.05,scale));e.add(g("rel-max"+i,v[3],.39,y,.045,scale));e.add(g("rel-close"+i,")",.445,y,.01,scale));e.add(g("abs-result"+i,v[4],.50,y,.045,scale));e.add(g("abs-open"+i,"("+v[5],.56,y,.055,scale));e.add(g("abs-max"+i,v[6],.63,y,.055,scale));e.add(g("abs-close"+i,")",.70,y,.01,scale));}
        if(reverseInput)java.util.Collections.reverse(e);return new ExtractedPage(1,"synthetic",new PageLayout(e));
    }
    private PositionedText g(String id,String text,double x,double y,double width,double scale){return new PositionedText(id,text,new BoundingBox(x*scale,y*scale,(x+width)*scale,(y+.012)*scale),TextGranularity.TOKEN,null,null);}
    private List<LogicalLabRow> multi(ExtractedPage page) {
        return reconstructor.reconstruct(page).stream().filter(r -> !r.measurementGroups().isEmpty()).toList();
    }
}
