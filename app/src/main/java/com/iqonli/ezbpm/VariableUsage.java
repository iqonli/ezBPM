package com.iqonli.ezbpm;

import java.util.*;

/** References contributing to the rendered timing, including transitive SET values. */
final class VariableUsage {
    static Set<Long> usedCardIds(List<LoopFormatCodec.Command> commands,List<Long> ids) {
        Map<String,Integer> definitions=new HashMap<>();
        ArrayDeque<String> pending=new ArrayDeque<>();
        for(int i=0;i<commands.size();i++) {
            LoopFormatCodec.Command c=commands.get(i);
            if(c.set)definitions.put(c.name,i);
            else if(!c.play) {
                pending.addAll(NumericExpression.variables(c.value));
                pending.addAll(NumericExpression.variables(c.numerator));
                pending.addAll(NumericExpression.variables(c.denominator));
            }
        }
        Set<String> visited=new HashSet<>();Set<Long> used=new HashSet<>();
        while(!pending.isEmpty()) {
            String name=pending.removeFirst();
            if(!visited.add(name))continue;
            Integer index=definitions.get(name);
            if(index==null)continue;
            used.add(ids.get(index));
            pending.addAll(NumericExpression.variables(commands.get(index).value));
        }
        return Collections.unmodifiableSet(used);
    }
}
