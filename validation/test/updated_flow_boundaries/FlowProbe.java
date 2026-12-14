import java.io.File;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
public class FlowProbe {
 public static void main(String[] args) {
  var result = Builder.build(new File(args[0]), new BuildConfiguration(), true);
  for (var project : result.getProjects()) {
   for (var source : project.getSourceFiles())
    for (var error : result.getErrors().in(source.getSource()).getAll())
     System.out.println("ERROR\t" + source.getSource().getAbsolutePath() + "\t" + error.getMessage());
   for (var test : project.getTestCases()) {
    System.out.println("TEST\t" + test.getName());
    var size = new TestSizeCalculator().calculate(test);
    for (var call : size.getUnresolvedCalls())
     System.out.println("UNRESOLVED\t" + test.getName() + "\t" + call.getKeyword() + "\t" + call.getResolutionReason() + "\t" + call.getDynamicOrigin() + "\t" + String.join("|", call.getResolvedKeywords()));
   }
  }
 }
}
