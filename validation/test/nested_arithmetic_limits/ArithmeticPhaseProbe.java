import java.io.File;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
public class ArithmeticPhaseProbe {
 public static void main(String[] args) {
  long start=System.nanoTime();
  try {
   System.out.println("BUILD_START"); System.out.flush();
   var result=Builder.build(new File(args[0]),new BuildConfiguration(),true);
   System.out.println("BUILD_DONE\t"+((System.nanoTime()-start)/1000000)); System.out.flush();
   for(var project:result.getProjects()) for(var source:project.getSourceFiles())
    for(var error:result.getErrors().in(source.getSource()).getAll())
     System.out.println("BUILD_DIAGNOSTIC\t"+source.getSource().getAbsolutePath()+"\t"+error.getMessage());
   System.out.flush();
   for(var project:result.getProjects()) for(var test:project.getTestCases()) {
    long calc=System.nanoTime();
    System.out.println("CALCULATE_START\t"+test.getName()); System.out.flush();
    try {
     var size=new TestSizeCalculator().calculate(test);
     System.out.println("CALCULATE_DONE\t"+test.getName()+"\t"+size.getUnresolvedCallCount()+"\t"+((System.nanoTime()-calc)/1000000));
     for(var call:size.getUnresolvedCalls())
      System.out.println("UNRESOLVED\t"+test.getName()+"\t"+call.getSource()+"\t"+call.getLine()+"\t"+call.getKeyword()+"\t"+call.getResolutionReason()+"\t"+call.getDynamicOrigin()+"\t"+call.getDynamicChain());
    } catch(Throwable e) {System.out.println("CALCULATE_FAILURE\t"+test.getName()+"\t"+e.getClass().getName()+"\t"+e.getMessage());e.printStackTrace(System.out);System.out.flush();System.exit(2);}
    System.out.flush();
   }
  } catch(Throwable e) {System.out.println("BUILD_FAILURE\t"+e.getClass().getName()+"\t"+e.getMessage());e.printStackTrace(System.out);System.out.flush();System.exit(3);}
 }
}
