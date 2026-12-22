import java.io.*;import java.util.*;import java.util.jar.*;
import app.morphe.patcher.patch.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;

/** Loads every patch and resolves every extension dependency, including unnamed initializers. */
public final class CheckBundle {
 public static void main(String[] args)throws Exception {
  try(var jar=new JarFile(args[0])) {
   var headers=jar.getManifest().getMainAttributes();
   if(!"Ruslin".equals(headers.getValue("Name")) || !headers.getValue("Description").startsWith("Ruslin ")
      || !headers.getValue("Author").startsWith("Ruslin "))throw new IllegalStateException("Unexpected bundle branding");
   var expectedExtensions=Set.of(
       "extensions/facebook/facebook.mpe", "extensions/facebook/shared.mpe",
       "extensions/instagram/instagram.mpe", "extensions/instagram/shared.mpe",
       "extensions/tiktok/tiktok.mpe", "extensions/tiktok/shared.mpe",
       "extensions/messenger/messenger.mpe");
   var bundledExtensions=new TreeSet<String>();
   jar.stream().filter(e->!e.isDirectory() && e.getName().startsWith("extensions/"))
       .forEach(e->bundledExtensions.add(e.getName()));
   if(!expectedExtensions.equals(bundledExtensions))
    throw new IllegalStateException("Unexpected extension inventory: "+bundledExtensions);
   var entry=jar.getJarEntry("buwin/canonical-inputs.json");
   if(entry==null)throw new IllegalStateException("Missing build inputs");
   String json=new String(jar.getInputStream(entry).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
   StringBuilder text=new StringBuilder("hushgram-production-inputs-v1\n");
   for(String key:List.of("source","catalog","toolchain")) {
    var pattern=java.util.regex.Pattern.compile("\""+key+"Sha256\"\\s*:\\s*\"([0-9a-f]{64})\"");
    var match=pattern.matcher(json);if(!match.find())throw new IllegalStateException("Missing input digest: "+key);
    text.append(key).append(':').append(match.group(1)).append('\n');
   }
   String id="hg1:"+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
   if(!id.equals(jar.getManifest().getMainAttributes().getValue("HushGram-Build-Identity")))throw new IllegalStateException("Build identity mismatch");
  }
  var loader=new PatchLoader.Jar(Set.of(new File(args[0])));
  var named=loader.stream().toList();var seen=Collections.newSetFromMap(new IdentityHashMap<Patch,Boolean>());
  var queue=new ArrayDeque<Patch>();queue.addAll(named);int extensions=0;
  Map<String,Integer> targets=new TreeMap<>();Map<String,Set<String>> names=new TreeMap<>();
  for(Patch patch:named) {
   if(patch.getName()==null)continue;
   if(patch.getCompatibility()==null)throw new IllegalStateException("Named patch has no package boundary: "+patch.getName());
   for(var c:patch.getCompatibility()) {
    String pkg=c.getPackageName();if(pkg==null)throw new IllegalStateException("Unbounded patch: "+patch.getName());
    if(pkg.equals("com.facebook.katana") || pkg.equals("com.instagram.android")) {
     boolean fb=pkg.equals("com.facebook.katana");
     var versions=c.getTargets();
     if(!patch.getDefault() || versions.size()!=1 || c.getApkFileType()!=ApkFileType.XAPK
        || !versions.get(0).getVersion().equals(fb?"591.1.0.61.56":"459.1.0.56.68")
        || !versions.get(0).getVersionCodes().equals(Map.of(SupportedAbi.ARM64_V8A,fb?708120120:386514807)))
      throw new IllegalStateException("Unexpected target or default for "+pkg+": "+patch.getName());
    }
    if(pkg.equals("com.facebook.orca") && (!patch.getOptions().isEmpty() || !patch.getDefault() || c.getTargets().size()!=1
       || !"591.1.0.72.94".equals(c.getTargets().get(0).getVersion())))
     throw new IllegalStateException("Unexpected Messenger options, version or default: "+patch.getName());
    if(pkg.equals("com.zhiliaoapp.musically") && (!patch.getOptions().isEmpty() || !patch.getDefault() || c.getTargets().size()!=1
       || !"48.3.3".equals(c.getTargets().get(0).getVersion())))
     throw new IllegalStateException("Unexpected TikTok options, version or default: "+patch.getName());
    targets.merge(pkg,1,Integer::sum);
    if(!names.computeIfAbsent(pkg,k->new HashSet<>()).add(patch.getName()))throw new IllegalStateException("Ambiguous patch name for "+pkg+": "+patch.getName());
   }
  }
  while(!queue.isEmpty()) {
   var patch=queue.remove();if(!seen.add(patch))continue;queue.addAll(patch.getDependencies());
   if(patch instanceof BytecodePatch bytecode)for(var provider:bytecode.getExtensionStreamProviders$morphe_patcher())for(var stream:provider.get())try(var input=stream.get()) {
    if(input==null)throw new IllegalStateException("Missing extension for "+patch.getName());
    byte[] data=input.readAllBytes();var dex=new DexBackedDexFile(Opcodes.getDefault(),java.nio.ByteBuffer.wrap(data));
    if(dex.getClasses().isEmpty())throw new IllegalStateException("Empty extension");
    extensions++;
   }
  }
  if(!names.keySet().equals(Set.of("com.facebook.katana","com.instagram.android","com.facebook.orca","com.zhiliaoapp.musically")))
   throw new IllegalStateException("Unexpected package catalog: "+names.keySet());
  var facebook=Set.of("Hide Dating","Ruslin Liquid Glass","AMOLED black theme","Unlock app icons","Open Messenger from the top bar",
      "Hide sponsored posts","Hide sponsored stories","Hide sponsored reels","Hide sponsored profile posts",
      "Hide sponsored search results","Hide sponsored Marketplace listings");
  if(!names.get("com.facebook.katana").equals(facebook))
   throw new IllegalStateException("Unexpected Facebook patches: "+names.get("com.facebook.katana"));
  var tiktok=Set.of("Ruslin Settings","Ruslin Liquid Glass","Hide feed ads","Skip the splash ad","Hide floating rewards",
      "Hide CAPTCHA popups","Block suggested video notifications","Show the progress bar","Show the progress bar thumbnail",
      "Remember playback speed","Resume videos after scrolling","Copy comments without username","Always show publish date",
      "Show follow status","Always upload in HD","Use system font","Remove unused language packs");
  if(!names.get("com.zhiliaoapp.musically").equals(tiktok))
   throw new IllegalStateException("Unexpected TikTok patches: "+names.get("com.zhiliaoapp.musically"));
  if(!names.get("com.instagram.android").equals(Set.of("Ruslin Liquid Glass","AMOLED black theme","Hide ads")))
   throw new IllegalStateException("Unexpected Instagram patches: "+names.get("com.instagram.android"));
  if(!names.getOrDefault("com.facebook.orca",Set.of()).equals(Set.of("Ruslin Liquid Glass","Hide Meta AI","Open Facebook links","Hide recent media quick send","Hide inbox Instants button")))throw new IllegalStateException("Unexpected Messenger patches");
  System.out.println("Public patches: "+named.size());targets.forEach((pkg,count)->System.out.println(pkg+": "+count));
  System.out.println("Resolved extension streams: "+extensions);System.out.println("PASS: all patch classes loaded; package boundaries, unique names and extension resources verified");
 }
}
