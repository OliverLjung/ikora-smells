/*
 *
 *     Copyright © 2019 - 2022 University of Luxembourg
 *
 *     Licensed under the Apache License, Version 2.0 (the "License")
 *     you may not use this file except in compliance with the License.
 *     You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *     Unless required by applicable law or agreed to in writing, software
 *     distributed under the License is distributed on an "AS IS" BASIS,
 *     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *     See the License for the specific language governing permissions and
 *     limitations under the License.
 */
package lu.uni.serval.ikora.core.analytics.clones;

import lu.uni.serval.ikora.core.model.*;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class KeywordCloneDetection {
    private final Set<Project> projects;
    private final Clones<KeywordDefinition> clones;

    private KeywordCloneDetection(Project project){
        this.projects = Collections.singleton(project);
        this.clones = new Clones<>();
    }

    private KeywordCloneDetection(Projects projects){
        this.projects = projects.asSet();
        this.clones = new Clones<>();
    }

    public static Clones<KeywordDefinition> findClones(Projects projects){
        KeywordCloneDetection detection = new KeywordCloneDetection(projects);
        return detection.run();
    }

    public static Clones<KeywordDefinition> findClones(Project project){
        KeywordCloneDetection detection = new KeywordCloneDetection(project);
        return detection.run();
    }

    public static Clones.Type getCloneType(KeywordDefinition k1, KeywordDefinition k2){
        return getCloneType(new CloneHash(k1), new CloneHash(k2));
    }

    private Clones<KeywordDefinition> run(){
        List<CloneHash> nodes = new ArrayList<>();
        for (Project project : projects) {
            Stream.concat(project.getTestCases().stream(), project.getUserKeywords().stream())
                    .filter(keyword -> keyword.getStepCount() > 1)
                    .map(CloneHash::new)
                    .forEach(nodes::add);
        }

        for (Clones.Type type : List.of(Clones.Type.TYPE_1, Clones.Type.TYPE_2, Clones.Type.TYPE_3)) {
            Map<Integer, List<CloneHash>> groups = nodes.stream().collect(Collectors.groupingBy(node -> node.getHash(type)));
            for (Map.Entry<Integer, List<CloneHash>> group : groups.entrySet()) {
                if (group.getValue().size() > 1) {
                    clones.addCluster(group.getKey(), type, matchingMembers(type, group.getValue()));
                }
            }
        }
        return clones;
    }

    private static List<KeywordDefinition> matchingMembers(Clones.Type type, List<CloneHash> members) {
        if (type == Clones.Type.TYPE_1) {
            return members.stream().map(node -> node.keyword).toList();
        }
        if (type == Clones.Type.TYPE_2) {
            int firstType1 = members.get(0).type1;
            return members.stream().allMatch(node -> node.type1 == firstType1)
                    ? List.of() : members.stream().map(node -> node.keyword).toList();
        }
        // A type 3 member needs a partner differing in both stronger hashes.
        var sameType1 = members.stream().collect(Collectors.groupingBy(node -> node.type1, Collectors.counting()));
        var sameType2 = members.stream().collect(Collectors.groupingBy(node -> node.type2, Collectors.counting()));
        var sameBoth = members.stream().collect(Collectors.groupingBy(CloneHash::strongerHashes, Collectors.counting()));
        return members.stream()
                .filter(node -> members.size() > sameType1.get(node.type1) + sameType2.get(node.type2) - sameBoth.get(node.strongerHashes()))
                .map(node -> node.keyword).toList();
    }

    private record StrongerHashes(int type1, int type2) {}

    private static Clones.Type getCloneType(CloneHash c1, CloneHash c2){
        if(isTooShort(c1.keyword, c2.keyword)){
            return Clones.Type.NONE;
        }

        if(c1.type1 == c2.type1){
            return Clones.Type.TYPE_1;
        }
        else if(c1.type2 == c2.type2){
            return Clones.Type.TYPE_2;
        }
        else if(c1.type3 == c2.type3){
            return Clones.Type.TYPE_3;
        }

        return Clones.Type.NONE;
    }

    private static boolean isTooShort(KeywordDefinition keyword1, KeywordDefinition keyword2){
        return keyword1.getStepCount() <= 1 || keyword2.getStepCount() <= 1;
    }

    static class CloneHash {
        final KeywordDefinition keyword;
        final int type1;
        final int type2;
        final int type3;

        CloneHash(KeywordDefinition keyword){
            this.keyword = keyword;
            this.type1 = hash(Clones.Type.TYPE_1);
            this.type2 = hash(Clones.Type.TYPE_2);
            this.type3 = hash(Clones.Type.TYPE_3);
        }

        private StrongerHashes strongerHashes() {
            return new StrongerHashes(type1, type2);
        }

        private int hash(Clones.Type type){
            return this.keyword.getSteps().stream()
                    .map(s -> toString(s, type))
                    .filter(s -> !s.isEmpty())
                    .reduce(7, this::accumulate, Integer::sum);
        }

        private int accumulate(int result, String string) {
            return 31 * result + string.hashCode();
        }

        private String toString(Step step, Clones.Type type){
            StringBuilder builder = new StringBuilder();

            switch (type){
                case TYPE_1: buildType1(builder, step); break;
                case TYPE_2: buildType2(builder, step); break;
                case TYPE_3: buildType3(builder, step); break;
                default: throw new IllegalStateException("Unexpected clone type: " + type);
            }

            return builder.toString();
        }

        private void buildType1(StringBuilder builder, Step step){
            builder.append(step.toString());
            builder.append("\n");

            for(Step child: step.getSteps()){
                buildType1(builder, child);
            }
        }

        private void buildType2(StringBuilder builder, Step step){
            appendReturnValues(builder, step);
            appendCall(builder, step);
            builder.append("\n");

            for(Step child: step.getSteps()){
                buildType2(builder, child);
            }
        }

        private void buildType3(StringBuilder builder, Step step){
            if(isLog(step)){
               return;
            }

            appendReturnValues(builder, step);
            appendCall(builder, step);
            builder.append("\n");

            for(Step child: step.getSteps()){
                buildType3(builder, child);
            }
        }

        private void appendReturnValues(StringBuilder builder, Step step){
            if(step instanceof Assignment assignment){
                final int valueCount = assignment.getLeftHandOperand().size();
                for(int i = 0; i < valueCount; ++i){
                    builder.append("\t");
                    builder.append(String.format("[arg_%d]", i));
                }
            }
        }

        private void appendCall(StringBuilder builder, Step step){
            if(step instanceof ControlBlock){
                ControlBlock block = (ControlBlock) step;
                builder.append(block.getKind()).append(":").append(block.getLoopMode()).append(":")
                        .append(block.getIterators().size()).append(":").append(block.getArgumentList().size()).append("\t");
            }
            if(step instanceof ForLoop){
                builder.append("FOR:\t");
            }

            final Optional<KeywordCall> call = step.getKeywordCall();

            if(call.isPresent()){
                call.get().getKeyword().ifPresent(value -> builder.append(value.getName()));
                final int argumentCount = call.get().getArgumentList().size();
                for(int i = 0; i < argumentCount; ++i){
                    builder.append(String.format("[var_%d]", i));
                    builder.append("\t");
                }

            }
        }

        private boolean isLog(Step step){
            return step.getKeywordCall()
                    .map(KeywordCall::getKeywordType)
                    .map(t -> t == Keyword.Type.LOG)
                    .orElse(false);
        }

        public int getHash(Clones.Type type) {
            switch (type){
                case TYPE_1: return type1;
                case TYPE_2: return type2;
                case TYPE_3: return type3;
                default: throw new IllegalStateException("Unexpected clone type: " + type);
            }
        }
    }
}
