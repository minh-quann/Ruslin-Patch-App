import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import java.io.File;

/** Verify the actual Messenger 348119572 APK before and after patching. */
public final class VerifyQuickSend {
    private static final String DETECTOR = "LX/A3M;->A01(LX/76e;Lkotlin/jvm/functions/Function0;)V";

    private static final String INSTANTS = "LX/24H;->A0I(LX/24H;)V";

    private static void check(String path, boolean patched) throws Exception {
        var dex = DexFileFactory.loadDexContainer(new File(path), Opcodes.getDefault());
        var matches = new java.util.HashSet<String>();
        for (String entry : dex.getDexEntryNames()) {
            for (var cls : dex.getEntry(entry).getDexFile().getClasses()) {
                if (!cls.getType().equals("LX/A3M;") && !cls.getType().equals("LX/24H;")) continue;
                for (var method : cls.getMethods()) {
                    String id = method.toString();
                    if (!id.equals(DETECTOR) && !id.equals(INSTANTS)) continue;
                    if (!matches.add(id)) throw new AssertionError("Duplicate entry: " + id);
                    var first = method.getImplementation().getInstructions().iterator().next().getOpcode();
                    if ((first == Opcode.RETURN_VOID) != patched)
                        throw new AssertionError("Unexpected entry for " + id + ": " + first);
                    System.out.println((patched ? "Patched" : "Original") + " " + id + ": " + first);
                }
            }
        }
        if (matches.size() != 2) throw new AssertionError("Expected both entry points, found " + matches);
    }

    public static void main(String[] args) throws Exception {
        check(args[0], false);
        check(args[1], true);
    }
}
