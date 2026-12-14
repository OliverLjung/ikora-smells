import java.io.File;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
public class MetricsProbe {
 public static void main(String[] args) {
  var result = Builder.build(new File(args[0]), new BuildConfiguration(), true);
  for (var project : result.getProjects()) for (var test : project.getTestCases()) {
   var size = new TestSizeCalculator().calculate(test);
   System.out.printf("METRICS\t%s\t%d\t%d\t%d\t%d\t%d%n", test.getName(), size.getTestLoc(), size.getTestSloc(), size.getInclusiveLoc(), size.getInclusiveSloc(), size.getUnresolvedCallCount());
  }
 }
}
