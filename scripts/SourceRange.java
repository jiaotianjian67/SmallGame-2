import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import javax.tools.ToolProvider;
import java.util.List;

/** Parse only. No project classes, class loading or annotation processing. */
class SourceRange {
    public static void main(String[] args) throws Exception {
        var compiler=ToolProvider.getSystemJavaCompiler();
        try (var fm=compiler.getStandardFileManager(null,null,java.nio.charset.StandardCharsets.UTF_8)) {
            var task=(JavacTask)compiler.getTask(null,fm,null,List.of("-proc:none"),null,
                fm.getJavaFileObjects(args[0]));
            var positions=Trees.instance(task).getSourcePositions();
            for(var unit:task.parse()){
                new TreeScanner<Void,Void>(){
                    public Void visitMethod(MethodTree node,Void unused){
                        if(node.getName().contentEquals(args[1])){
                            var start=positions.getStartPosition(unit,node);
                            var end=positions.getEndPosition(unit,node);
                            if(start>=0 && end>start)System.out.println(unit.getLineMap().getLineNumber(start)
                                +"-"+unit.getLineMap().getLineNumber(end-1));
                        }
                        return super.visitMethod(node,unused);
                    }
                }.scan(unit,null);
            }
        }
    }
}
