package dev.ascii.engine.ai.inference;
public class MetadataTest {
    public static void main(String[] args) {
        ModelInfo m=new ModelInfo(new java.io.File(args[0]).getAbsoluteFile());
        if(!"llama".equals(m.arch)||!"JNI lifecycle fixture".equals(m.name))throw new AssertionError(m.arch+" "+m.name);
    }
}
