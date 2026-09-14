package com.repocare.backend.report.extraction;
import java.util.*;

public final class HeaderFamilyFixture {
 public static ExtractedPage page(boolean hierarchical,double scale,String...labels){
  List<PositionedText> e=new ArrayList<>();
  if(hierarchical){
   add(e,"Relative",.38,.1,.08,scale); add(e,"Absolute",.75,.1,.08,scale);
   add(e,"Result",.28,.135,.06,scale); add(e,"%",.35,.135,.02,scale); add(e,"Normal",.48,.135,.07,scale);
   add(e,"Result",.62,.135,.06,scale); add(e,"/ccm",.69,.135,.055,scale); add(e,"Normal",.83,.135,.07,scale);
  }else{
   add(e,"Percent",.20,.135,.075,scale);add(e,"Values",.28,.135,.07,scale);
   add(e,"Absolute",.62,.135,.09,scale);add(e,"Values",.73,.135,.07,scale);
  }
  StringBuilder raw=new StringBuilder("COMPLETE BLOOD COUNT\n");
  for(int i=0;i<labels.length;i++){
   double y=.18+i*.045;add(e,labels[i],.04,y,.13,scale);
   if(hierarchical){add(e,"42",.30,y,.025,scale);add(e,"20-60",.48,y,.06,scale);add(e,"2100",.64,y,.04,scale);add(e,"1000-5000",.82,y,.08,scale);}
   else{add(e,"42",.30,y,.025,scale);add(e,"%",.39,y,.02,scale);add(e,"2.1",.60,y,.03,scale);add(e,"x10^9/L",.70,y,.07,scale);add(e,"1-5",.85,y,.04,scale);}
   raw.append(labels[i]).append('\n');
  }
  return new ExtractedPage(1,raw.toString(),new PageLayout(e));
 }
 public static void add(List<PositionedText> e,String t,double x,double y,double w,double s){
  e.add(new PositionedText("f"+e.size(),t,new BoundingBox(x*s,y*s,(x+w)*s,(y+.012)*s),TextGranularity.TOKEN,null,null));
 }
}
