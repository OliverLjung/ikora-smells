import java.io.File;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
public class SizePhaseProbe {
 public static void main(String[] args) {
  try {
   System.out.println("BUILD_START"); System.out.flush();
   var r=Builder.build(new File(args[0]),new BuildConfiguration(),true);
   System.out.println("BUILD_DONE"); System.out.flush();
   for(var p:r.getProjects()) for(var t:p.getTestCases()) {
    System.out.println("CALCULATE_START\t"+t.getName()); System.out.flush();
    try {
     var v=new TestSizeCalculator().calculate(t);
     System.out.println("CALCULATE_DONE\t"+t.getName()+"\t"+v.getUnresolvedCallCount());
     for(var u:v.getUnresolvedCalls()) System.out.println("UNRESOLVED\t"+t.getName()+"\t"+u.getKeyword()+"\t"+u.getResolutionReason()+"\t"+u.getDynamicOrigin());
    } catch(Throwable e) {
     System.out.println("CALCULATE_FAILURE\t"+t.getName()+"\t"+e.getClass().getName()+"\t"+e.getMessage());e.printStackTrace(System.out);System.exit(2);
    }
    System.out.flush();
   }
  } catch(Throwable e) {System.out.println("BUILD_FAILURE\t"+e.getClass().getName()+"\t"+e.getMessage());e.printStackTrace(System.out);System.exit(3);}
 }
}
