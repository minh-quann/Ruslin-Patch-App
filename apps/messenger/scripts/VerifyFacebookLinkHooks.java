// Checks serialized hooks in the patched 591.1 arm64 APK, without installing it.
import java.io.File;import java.util.*;
import com.android.tools.smali.dexlib2.*;import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
public class VerifyFacebookLinkHooks {
 public static void main(String[] args)throws Exception{
  var dex=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.getDefault());var helpers=new HashSet<String>();int browser=0,nativeLink=0,mutator=0;
  for(String entry:dex.getDexEntryNames())for(ClassDef c:dex.getEntry(entry).getDexFile().getClasses()){
   if(c.getType().equals("Lapp/hushmessenger/extension/FamilyLinks;")){
    for(Method method:c.getMethods())if(method.getImplementation()!=null)helpers.add(method.getName());
   }
   if(c.getType().startsWith("Lapp/"))continue;
   for(Method m:c.getMethods()){
    if(m.getImplementation()==null)continue;List<Instruction> code=new ArrayList<>();m.getImplementation().getInstructions().forEach(code::add);
    for(int i=0;i<code.size();i++){
     if(!(code.get(i) instanceof ReferenceInstruction ref))continue;
     if(ref.getReference().toString().equals("Lapp/hushmessenger/extension/FamilyLinks;->prepareFacebookIntent(Landroid/content/Context;Landroid/content/Intent;)V")){
      int start=m.getImplementation().getRegisterCount()-m.getParameterTypes().size()-1;
      if(i!=2 || (m.getAccessFlags() & 8)!=0 || m.getParameterTypes().size()!=3
        || ((TwoRegisterInstruction)code.get(0)).getRegisterB()!=start+1
        || ((TwoRegisterInstruction)code.get(1)).getRegisterB()!=start+2)throw new AssertionError("last-mile context/intent mismatch");
      mutator++;System.out.println("PASS native CrossApp transformer: original Context/Intent; preserves native launch and continuation");continue;
     }
     if(!ref.getReference().toString().equals("Lapp/hushmessenger/extension/FamilyLinks;->openFacebookUri(Landroid/content/Context;Landroid/net/Uri;)Z"))continue;
     if(i!=2 || code.get(0).getOpcode()!=Opcode.MOVE_OBJECT_FROM16 || code.get(1).getOpcode()!=Opcode.MOVE_OBJECT_FROM16 || code.get(3).getOpcode()!=Opcode.MOVE_RESULT || code.get(4).getOpcode()!=Opcode.IF_EQZ)throw new AssertionError("hook is not before native routing");
     int expected=code.get(4).getCodeUnits()+code.get(5).getCodeUnits()+code.get(6).getCodeUnits();
     if(((OffsetInstruction)code.get(4)).getCodeOffset()!=expected)throw new AssertionError("decline fails to execute original entry");
     int first=((TwoRegisterInstruction)code.get(0)).getRegisterB(),second=((TwoRegisterInstruction)code.get(1)).getRegisterB();
     boolean isStatic=(m.getAccessFlags() & 8)!=0;
     int start=m.getImplementation().getRegisterCount()-m.getParameterTypes().size()-(isStatic?0:1);
     if(m.getParameterTypes().size()==12){
      browser++;if(first!=start+1 || second!=start+3 || code.get(5).getOpcode()!=Opcode.SGET_OBJECT || code.get(6).getOpcode()!=Opcode.RETURN_OBJECT)throw new AssertionError("coroutine parameter/result mismatch");
      String result=((ReferenceInstruction)code.get(5)).getReference().toString();
      if(!result.equals("LX/WlM;->A05:LX/WlM;"))throw new AssertionError("stock 591 native immediate result mismatch: "+result);
      System.out.println("PASS browser coroutine: before BrowserLite/external selection; high parameters preserved; native success enum; decline runs original entry");
     }else{
      nativeLink++;if(isStatic || first!=start+1 || second!=start+2 || code.get(5).getOpcode()!=Opcode.CONST_4 || code.get(6).getOpcode()!=Opcode.RETURN)throw new AssertionError("native link signature mismatch");
      System.out.println("PASS FacebookLinksHelper: before CrossAppLauncher; only successful launch returns true; decline runs original entry");
     }
    }
   }
  }
  if(!helpers.containsAll(Set.of("openFacebookUri","prepareFacebookIntent")))throw new AssertionError("Missing FamilyLinks runtime methods");
  if(browser!=1 || nativeLink!=1 || mutator!=1)throw new AssertionError("Expected three hooks once, got "+browser+"/"+nativeLink+"/"+mutator);
 }
}
