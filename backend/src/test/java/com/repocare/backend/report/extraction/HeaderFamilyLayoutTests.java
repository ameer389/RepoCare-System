package com.repocare.backend.report.extraction;
import static org.assertj.core.api.Assertions.assertThat;
import java.util.*;
import org.junit.jupiter.api.Test;
class HeaderFamilyLayoutTests {
 private List<LogicalLabRow> rows(ExtractedPage p){return new LogicalLabRowReconstructor().reconstruct(p);}
 @Test void asymmetricGroupsHaveIndependentOptionalReferences(){
  var r=rows(HeaderFamilyFixture.page(false,1,"Test Alpha","Test Beta","Test Gamma")).stream().filter(x->!x.measurementGroups().isEmpty()).toList();
  assertThat(r).hasSize(3);
  for(var row:r){assertThat(row.measurementGroups().get(0).referenceText()).isEmpty();assertThat(row.measurementGroups().get(0).unitText()).isEqualTo("%");assertThat(row.measurementGroups().get(1).referenceText()).isEqualTo("1-5");assertThat(row.measurementGroups().get(1).unitText()).isEqualTo("x10^9/L");}
 }
 @Test void hierarchicalParentsOwnTheirChildColumnsAtDifferentScales(){
  for(double scale:List.of(1.,.65)){
   var r=rows(HeaderFamilyFixture.page(true,scale,"Test Alpha","Test Beta")).stream().filter(x->!x.measurementGroups().isEmpty()).toList();
   assertThat(r).hasSize(2);
   assertThat(r.get(0).measurementGroups().get(0).headerText()).startsWith("Relative Result");
   assertThat(r.get(0).measurementGroups().get(1).headerText()).startsWith("Absolute Result");
   assertThat(r.get(0).measurementGroups().get(1).unitText()).isEqualTo("/ccm");
  }
 }
 @Test void labelOnlyNextRowDoesNotContaminateCompletedGroups(){
  var p=HeaderFamilyFixture.page(false,1,"Test Alpha","Test Beta");var e=new ArrayList<>(p.layout().elements());
  HeaderFamilyFixture.add(e,"Independent Section",.04,.27,.13,1);
  assertThat(rows(new ExtractedPage(1,p.text(),new PageLayout(e))).stream().filter(r->!r.measurementGroups().isEmpty()))
   .extracting(LogicalLabRow::labelRegionText).containsExactly("Test Alpha","Test Beta");
 }
 @Test void wrappedUnitsAndParenthesizedLabelsKeepSameColumnOwnership(){
  List<PositionedText> e=new ArrayList<>();
  String[] h={"Test Name","Result","Unit","Reference"};double[] x={.05,.35,.55,.8};
  for(int j=0;j<4;j++) HeaderFamilyFixture.add(e,h[j],x[j],.1,.08,1);
  for(int i=0;i<3;i++){
   double y=.14+i*.06;
   HeaderFamilyFixture.add(e,"Test Alpha (",.05,y,.13,1);HeaderFamilyFixture.add(e,"17",.35,y,.035,1);
   HeaderFamilyFixture.add(e,"Thousands /",.55,y,.11,1);HeaderFamilyFixture.add(e,"10-20",.8,y,.06,1);
   HeaderFamilyFixture.add(e,"specimen)",.05,y+.018,.1,1);HeaderFamilyFixture.add(e,"cmm",.55,y+.018,.04,1);
  }
  var r=rows(new ExtractedPage(1,"unchanged",new PageLayout(e)));
  assertThat(r).hasSize(3).allSatisfy(v->{assertThat(v.associationStatus()).isEqualTo(LogicalLabRow.AssociationStatus.RELIABLE);assertThat(v.unitText().replace(" ","")).isEqualTo("Thousands/cmm");assertThat(v.labelRegionText()).contains("specimen)");});
 }
 @Test void absentParentDoesNotLicenseHierarchicalHeaderMeaning(){
  var p=HeaderFamilyFixture.page(true,1,"Test Alpha","Test Beta");
  var e=p.layout().elements().stream().filter(x->!x.text().equals("Absolute")).toList();
  assertThat(rows(new ExtractedPage(1,p.text(),new PageLayout(e))).stream().filter(r->!r.measurementGroups().isEmpty())).isEmpty();
 }
 @Test void indentedIncompleteNumericSubrowsDoNotEndTheTableOrBecomeGroups(){
  var p=HeaderFamilyFixture.page(true,1,"Test Alpha","Test Beta","Test Gamma");
  var e=new ArrayList<>(p.layout().elements());
  HeaderFamilyFixture.add(e,"Subrecord",.12,.203,.10,1);
  HeaderFamilyFixture.add(e,"5",.46,.203,.02,1);
  assertThat(rows(new ExtractedPage(1,p.text(),new PageLayout(e))).stream().filter(r->!r.measurementGroups().isEmpty()))
    .extracting(LogicalLabRow::labelRegionText).containsExactly("Test Alpha","Test Beta","Test Gamma");
 }
 @Test void outerReferenceColumnCanContainLongRangesWithoutCrossingAnotherColumn(){
  var p=HeaderFamilyFixture.page(true,1,"Test Alpha","Test Beta");
  var e=p.layout().elements().stream().map(t->t.text().equals("1000-5000")
    ? new PositionedText(t.id(),t.text(),new BoundingBox(t.boundingBox().left(),t.boundingBox().top(),.96,t.boundingBox().bottom()),t.granularity(),null,null):t).toList();
  assertThat(rows(new ExtractedPage(1,p.text(),new PageLayout(e))).stream().filter(r->!r.measurementGroups().isEmpty())).hasSize(2);
 }
 @Test void combinedResultUnitCellsMustNotBecomeACompetingUnitColumn(){
  List<PositionedText> e=new ArrayList<>();
  HeaderFamilyFixture.add(e,"Test Name",.05,.1,.13,1);
  HeaderFamilyFixture.add(e,"Result",.35,.1,.08,1);
  HeaderFamilyFixture.add(e,"Reference",.8,.1,.08,1);
  for(int i=0;i<3;i++){
   double y=.14+i*.04;
   HeaderFamilyFixture.add(e,"Test Alpha",.05,y,.13,1);
   HeaderFamilyFixture.add(e,"17 g/dL",.35,y,.08,1);
   HeaderFamilyFixture.add(e,"10-20",.8,y,.08,1);
  }
  assertThat(rows(new ExtractedPage(1,"legacy",new PageLayout(e))))
   .hasSize(3).allSatisfy(r->{assertThat(r.resultText()).isEqualTo("17");assertThat(r.unitText()).isEqualTo("g/dL");assertThat(r.associationStatus()).isEqualTo(LogicalLabRow.AssociationStatus.RELIABLE);});
 }
 @Test void wrappedLabelAndUnitContinuationCompletesThePrecedingRecord(){
  var r=rows(wrappedOwnershipPage("Test Alpha (", "specimen)", true));
  assertThat(r).hasSize(2);
  assertThat(r.get(0).associationStatus()).isEqualTo(LogicalLabRow.AssociationStatus.RELIABLE);
  assertThat(r.get(0).labelRegionText()).isEqualTo("Test Alpha ( specimen)");
  assertThat(r.get(0).resultText()).isEqualTo("17");
  assertThat(r.get(0).unitText().replace(" ","")).isEqualTo("Thousands/cmm");
  assertThat(r.get(0).referenceText()).isEqualTo("10-20");
  assertThat(r.get(1).labelRegionText()).isEqualTo("Test Beta");
 }
 @Test void continuationLabelAlongsideUnitIsReliableRegardlessOfElementOrder(){
  var page=wrappedOwnershipPage("Test Alpha [", "detail]", true);
  var reversed=new ArrayList<>(page.layout().elements());
  java.util.Collections.reverse(reversed);
  assertThat(rows(new ExtractedPage(1,page.text(),new PageLayout(reversed))).get(0))
   .satisfies(r->{assertThat(r.associationStatus()).isEqualTo(LogicalLabRow.AssociationStatus.RELIABLE);assertThat(r.labelRegionText()).contains("detail]");assertThat(r.unitText().replace(" ","")).isEqualTo("Thousands/cmm");});
 }
 @Test void genuineCompetingLabelWithoutStructuralClosureRemainsAmbiguous(){
  var r=rows(wrappedOwnershipPage("", "Independent Label", false));
  assertThat(r).hasSize(2).allSatisfy(row->{assertThat(row.associationStatus()).isEqualTo(LogicalLabRow.AssociationStatus.AMBIGUOUS);assertThat(row.ambiguityReasons()).contains("COMPETING_LABEL_OWNERSHIP");});
 }
 @Test void wrappedContinuationCannotCrossSectionBoundary(){
  var page=wrappedOwnershipPage("Test Alpha (", "Section Other)", false);
  assertThat(rows(page).get(0).labelRegionText()).isEqualTo("Test Alpha (");
 }
 private ExtractedPage wrappedOwnershipPage(String firstLabel,String continuation,boolean partialUnit){
  List<PositionedText> e=new ArrayList<>();String[] h={"Test Name","Result","Unit","Reference"};double[] x={.05,.35,.55,.8};
  for(int i=0;i<4;i++)HeaderFamilyFixture.add(e,h[i],x[i],.1,.08,1);
  HeaderFamilyFixture.add(e,firstLabel,.05,.16,.14,1);HeaderFamilyFixture.add(e,"17",.35,.16,.03,1);HeaderFamilyFixture.add(e,partialUnit?"Thousands /":"%",.55,.16,.11,1);HeaderFamilyFixture.add(e,"10-20",.8,.16,.06,1);
  HeaderFamilyFixture.add(e,continuation,.05,.178,.14,1);if(partialUnit)HeaderFamilyFixture.add(e,"cmm",.55,.178,.04,1);
  HeaderFamilyFixture.add(e,"Test Beta",.05,.196,.14,1);HeaderFamilyFixture.add(e,"18",.35,.196,.03,1);HeaderFamilyFixture.add(e,"%",.55,.196,.03,1);HeaderFamilyFixture.add(e,"10-20",.8,.196,.06,1);
  return new ExtractedPage(1,"legacy",new PageLayout(e));
 }
}
