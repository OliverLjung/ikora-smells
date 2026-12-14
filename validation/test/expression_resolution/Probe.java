import java.io.File;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
public class Probe {
 public static void main(String[] args) {
  var r = Builder.build(new File(args[0]), new BuildConfiguration(), true);
  for(var p:r.getProjects()) {
   for(var f:p.getSourceFiles()) for(var e:r.getErrors().in(f.getSource()).getAll()) System.out.println("ERROR\t"+f.getSource().getAbsolutePath()+"\t"+e.getMessage());
   for(var t:p.getTestCases()) {
    var a=new TestSizeCalculator().calculate(t);
    for(var u:a.getUnresolvedCalls()) System.out.println("UNRESOLVED\t"+t.getName()+"\t"+u.getLine()+"\t"+u.getKeyword()+"\t"+u.getResolutionReason()+"\t"+u.getDynamicOrigin());
   }
  }
 }
}
