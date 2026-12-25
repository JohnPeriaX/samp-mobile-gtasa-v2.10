package com.sampmobile.launcher.web;

import android.content.Context;
import com.sampmobile.launcher.utils.*;
import org.json.*;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Activity-scoped inventory capabilities. All calls run on the serial bridge worker. */
final class WebMods {
    private static final List<String> KEYS=Arrays.asList("modloader","aml_scripts","monet_scripts","cleo_scripts","jpatch");
    private final Map<String,Entry> visible=new HashMap<>();
    private final Map<String,WebModBackups.Slot> backups=new HashMap<>();
    private static final class Entry {
        final String group,name;
        final boolean enabled;
        final long size,modified;
        Entry(String group,String name,boolean enabled,File file){
            this.group=group;this.name=name;this.enabled=enabled;
            size=file.length();modified=file.lastModified();
        }
        boolean matches(File file){return file.length()==size&&file.lastModified()==modified;}
    }
    private String token(String group,String name,boolean enabled,File file){
        String id=UUID.randomUUID().toString();
        visible.put(id,new Entry(group,name,enabled,file));return id;
    }
    static String group(JSONObject args)throws Exception{
        String group=args.optString("group","modloader");
        if(!KEYS.contains(group))throw new IllegalArgumentException("Invalid mod group");
        return group;
    }
    static File root(Context c,String group){
        switch(group){
            case "modloader":return ModManager.getModLoaderDir(c);
            case "aml_scripts":return ModManager.getAmlModsDir(c);
            case "monet_scripts":return ModManager.getMonetDir(c);
            case "cleo_scripts":return ModManager.getCleoDir(c);
            default:throw new IllegalArgumentException("Invalid mod group");
        }
    }
    static File directChild(File root,String name)throws IOException{
        if(root==null||name==null||name.isEmpty()||name.equals(".")||name.equals("..")||
            name.indexOf('/')>=0||name.indexOf((char)92)>=0||name.indexOf((char)0)>=0)
            throw new IOException("Invalid inventory entry");
        File child=new File(root,name);
        if(!child.getCanonicalFile().equals(new File(root.getCanonicalFile(),name)))
            throw new IOException("Unsafe inventory entry");
        return child;
    }
    /** Existing native toggle deletes destination on collision; Web must never do that. */
    static File renameEnabled(File root,String name,boolean enabled)throws IOException{
        File file=directChild(root,name);
        if(!file.isFile())throw new IOException("File no longer exists");
        boolean disabled=name.toLowerCase(Locale.ROOT).endsWith(ModManager.DISABLED_SUFFIX);
        if(enabled!=disabled)return file;
        String next=enabled?name.substring(0,name.length()-ModManager.DISABLED_SUFFIX.length()):name+ModManager.DISABLED_SUFFIX;
        File dest=directChild(root,next);
        if(dest.exists())throw new IllegalStateException("Conflicting file already exists");
        if(!file.renameTo(dest))throw new IOException("Rename failed");
        if(!dest.isFile()||file.exists())throw new IOException("Rename not verified");
        return dest;
    }
    static void movePriority(List<ModManager.ModLoaderEntry> list,int index,int delta){
        if((delta!=-1&&delta!=1)||index<0||index>=list.size()||index+delta<0||index+delta>=list.size())
            throw new IllegalArgumentException("Invalid priority move");
        Collections.swap(list,index,index+delta);
        for(int i=0;i<list.size();i++)list.get(i).priority=(list.size()-i)*10;
    }
    private static List<ModManager.FileModEntry> files(Context c,String group){
        return "aml_scripts".equals(group)?ModManager.listAmlPlugins(c):
            "monet_scripts".equals(group)?ModManager.listMonetScripts(c):ModManager.listCleoScripts(c);
    }
    private static JSONObject disk(Context c)throws Exception{
        return new JSONObject(Utils.readJSONFromFile(ClientSettings.settingsFile(c))).getJSONObject("client").getJSONObject("settings");
    }
    private static void verifyFlags(Context c,Map<String,Object> updates)throws Exception{
        JSONObject saved=disk(c);
        for(Map.Entry<String,Object> e:updates.entrySet())
            if(!e.getValue().equals(saved.opt(e.getKey())))throw new IllegalStateException("Mod setting not verified");
    }
    JSONObject snapshot(Context c,JSONObject args)throws Exception{
        String group=group(args);int offset=args.optInt("offset",0);
        if(offset<0||offset>1000000)throw new IllegalArgumentException("Invalid page");
        visible.clear();backups.clear();
        if(c.getExternalFilesDir(null)==null)throw new IllegalStateException("Storage unavailable");
        ClientSettings settings=ClientSettings.loadLauncher(c);
        JSONObject out=new JSONObject(),flags=new JSONObject();
        for(String k:KEYS)if(!"jpatch".equals(k))flags.put(k,settings.getBoolean(k));
        out.put("flags",flags).put("abi",ModManager.getProcessAbiName()).put("jpatch",settings.getBoolean("jpatch_enabled"));
        JSONArray rows=new JSONArray();int total;
        if(Boolean.TRUE.equals(args.opt("backups"))&&!"jpatch".equals(group)){
            List<WebModBackups.Slot> list=WebModBackups.list(ModManager.getAndroidDataRootDir(c),group);
            total=list.size();offset=WebServerRepository.pageOffset(offset,total);
            for(int i=offset;i<Math.min(total,offset+30);i++){
                WebModBackups.Slot slot=list.get(i);
                String id=UUID.randomUUID().toString();backups.put(id,slot);
                rows.put(new JSONObject().put("id",id).put("name",slot.file.getName()).put("removed",slot.removed)
                    .put("size",slot.file.isFile()?GameDataVerifier.formatBytes(slot.size):"").put("enabled",false));
            }
            return out.put("backups",true).put("rows",rows).put("total",total).put("offset",offset);
        }
        if("jpatch".equals(group)){
            List<ModManager.JPatchOption> options=ModManager.loadJPatchOptions(c);
            JSONArray known=new JSONArray();int custom=0;
            for(ModManager.JPatchOption o:options){
                if(!o.fromKnownCatalog){custom++;continue;}
                known.put(new JSONObject().put("key",o.key).put("title",o.title).put("description",o.description)
                    .put("enabled",ModManager.parseIniBool(o.value,false)).put("safe",o.safeForSamp)
                    .put("recommended",ModManager.parseIniBool(o.defaultSafeValue,false)));
            }
            List<ModManager.FileModEntry> binaries=new ArrayList<>();
            for(ModManager.FileModEntry e:ModManager.listAmlPlugins(c))if(e.isJPatch)binaries.add(e);
            ModManager.FileModEntry binary=binaries.size()==1?binaries.get(0):null;
            out.put("options",known).put("customCount",custom).put("binaryCount",binaries.size())
                .put("binaryEnabled",binary!=null&&binary.enabled).put("binaryCompatible",binary!=null&&binary.abiCompatible)
                .put("configPresent",ModManager.getJPatchConfigFile(c).isFile());
            total=0;offset=0;
        }else if("modloader".equals(group)){
            List<ModManager.ModLoaderEntry> list=ModManager.listModLoaderPacks(c);total=list.size();offset=WebServerRepository.pageOffset(offset,total);
            for(int i=offset;i<Math.min(total,offset+30);i++){
                ModManager.ModLoaderEntry e=list.get(i);File f=directChild(root(c,group),e.name);
                rows.put(new JSONObject().put("id",token(group,e.name,e.enabled,f)).put("name",e.name).put("enabled",e.enabled)
                    .put("size",GameDataVerifier.formatBytes(e.totalBytes)).put("detail",e.fileCount+" files · priority "+e.priority)
                    .put("up",i>0).put("down",i+1<total));
            }
        }else{
            List<ModManager.FileModEntry> list=files(c,group);total=list.size();offset=WebServerRepository.pageOffset(offset,total);
            for(int i=offset;i<Math.min(total,offset+30);i++){
                ModManager.FileModEntry e=list.get(i);File f=directChild(root(c,group),e.name);
                rows.put(new JSONObject().put("id",token(group,e.name,e.enabled,f)).put("name",e.displayName).put("enabled",e.enabled)
                    .put("size",GameDataVerifier.formatBytes(e.sizeBytes)).put("detail",e.abiLabel==null?"":e.abiLabel)
                    .put("compatible",e.abiCompatible).put("jpatch",e.isJPatch));
            }
        }
        if("aml_scripts".equals(group))out.put("core",amlCore(c));
        return out.put("rows",rows).put("total",total).put("offset",offset);
    }
    private static JSONObject amlCore(Context c)throws Exception{
        File config=directChild(ModManager.getAmlConfigsDir(c),"ModLoaderCore.ini");
        IniDocument doc=IniDocument.load(config);
        String section="Preferences";
        return new JSONObject().put("present",config.isFile())
            .put("fakePackageName",doc.get(section,"FakePackageName","com.rockstargames.gtasa"))
            .put("printLogsToFile",ModManager.parseIniBool(doc.get(section,"PrintLogsToFile","0"),false))
            .put("verboseLogs",ModManager.parseIniBool(doc.get(section,"PrintLogsToFile_Verbose","0"),false))
            .put("logsAvailable",!ModManager.isRunningUnderX86Translation())
            .put("signalHandler",ModManager.parseIniBool(doc.get(section,"SignalHandler","0"),false));
    }
    static String checkedPackage(String name){
        if(name==null||name.length()>180||!name.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))
            throw new IllegalArgumentException("Invalid Android package name");
        return name;
    }
    JSONObject saveAmlCore(Context c,JSONObject args)throws Exception{
        if(!"aml_scripts".equals(group(args)))throw new IllegalArgumentException("Invalid AML group");
        JSONObject before=amlCore(c);
        String name=checkedPackage(args.getString("fakePackageName"));
        boolean logs=bool(args,"printLogsToFile"),verbose=bool(args,"verboseLogs");
        if(logs&&!before.getBoolean("logsAvailable"))throw new IllegalArgumentException("AML file logging unavailable on emulator translation");
        if(verbose&&!logs)throw new IllegalArgumentException("Enable file logging first");
        ModManager.AmlCoreSettings s=new ModManager.AmlCoreSettings();
        s.fakePackageName=name;s.printLogsToFile=logs;s.verboseLogs=verbose;
        s.showModsOverlay=false;s.signalHandler=before.getBoolean("signalHandler");
        ModManager.saveAmlCoreSettings(c,s);
        JSONObject after=amlCore(c);
        if(!after.getBoolean("present")||!name.equals(after.getString("fakePackageName"))||
            logs!=after.getBoolean("printLogsToFile")||verbose!=after.getBoolean("verboseLogs")||
            s.signalHandler!=after.getBoolean("signalHandler"))
            throw new IllegalStateException("AML config not verified");
        return snapshot(c,args);
    }
    private static boolean bool(JSONObject args,String key)throws Exception{
        Object v=args.opt(key);if(!(v instanceof Boolean))throw new IllegalArgumentException("Invalid boolean");
        return (Boolean)v;
    }
    JSONObject save(Context c,JSONObject args)throws Exception{
        String group=group(args);boolean enabled=bool(args,"enabled");
        if("jpatch".equals(group))throw new IllegalArgumentException("Use JPatch controls");
        Map<String,Object> update=Collections.singletonMap(group,enabled);
        ClientSettings.updateBatchSync(c,update);verifyFlags(c,update);
        return snapshot(c,args);
    }
    JSONObject change(Context c,JSONObject args)throws Exception{
        String group=group(args),op=args.getString("op");
        if(c.getExternalFilesDir(null)==null)throw new IllegalStateException("Storage unavailable");
        if("restore".equals(op)){
            WebModBackups.Slot slot=backups.get(args.getString("id"));
            if(slot==null||!group.equals(slot.group)||!bool(args,"confirmed")||!bool(args,"backups"))
                throw new IllegalArgumentException("Refresh backups and confirm restoration");
            try{WebModBackups.restore(ModManager.getAndroidDataRootDir(c),root(c,group),slot);}
            catch(IOException e){throw new IllegalStateException("Cannot restore. Check storage and existing names.");}
            return snapshot(c,args);
        }
        Entry target=visible.get(args.getString("id"));
        if(target==null||!group.equals(target.group))throw new IllegalArgumentException("Refresh inventory first");
        File f=directChild(root(c,group),target.name);
        if(!target.matches(f))throw new IllegalStateException("Inventory changed; refresh first");
        if("remove".equals(op)){
            if(!bool(args,"confirmed"))throw new IllegalArgumentException("Confirmation required");
            if("modloader".equals(group)){
                if(!f.isDirectory())throw new IllegalStateException("Pack no longer exists");
                boolean found=false;
                for(ModManager.ModLoaderEntry e:ModManager.listModLoaderPacks(c))
                    if(target.name.equals(e.name)&&target.enabled==e.enabled)found=true;
                if(!found)throw new IllegalStateException("Inventory changed; refresh first");
            }else{
                boolean found=false;
                for(ModManager.FileModEntry e:files(c,group))
                    if(target.name.equals(e.name)&&target.enabled==e.enabled&&!e.isJPatch)found=true;
                if(!found)throw new IllegalStateException("Inventory changed or protected JPatch binary");
            }
            File backups=WebModFiles.directory(ModManager.getAndroidDataRootDir(c),".web-mod-backup");
            WebModFiles.quarantine(f,backups,group);
            return snapshot(c,args);
        }
        if("modloader".equals(group)){
            if(!f.isDirectory())throw new IllegalStateException("Pack no longer exists");
            List<ModManager.ModLoaderEntry> list=ModManager.listModLoaderPacks(c);
            int index=-1;for(int i=0;i<list.size();i++)if(target.name.equals(list.get(i).name)){index=i;break;}
            if(index<0||list.get(index).enabled!=target.enabled)throw new IllegalStateException("Inventory changed; refresh first");
            if("toggle".equals(op))list.get(index).enabled=bool(args,"enabled");
            else if("move".equals(op)){
                Object delta=args.opt("delta");if(!(delta instanceof Integer))throw new IllegalArgumentException("Invalid move");
                movePriority(list,index,(Integer)delta);
            }else throw new IllegalArgumentException("Invalid mod operation");
            File config=directChild(root(c,group),"modloader.json");
            ModManager.saveModLoaderConfig(c,list);
            JSONArray saved=new JSONObject(Utils.readJSONFromFile(config)).getJSONArray("mods");
            Map<String,JSONObject> byName=new HashMap<>();
            for(int i=0;i<saved.length();i++){JSONObject o=saved.getJSONObject(i);byName.put(o.getString("name"),o);}
            for(ModManager.ModLoaderEntry e:list){
                JSONObject o=byName.get(e.name);
                if(o==null||o.getBoolean("enabled")!=e.enabled||o.getInt("priority")!=e.priority)
                    throw new IllegalStateException("Pack configuration not verified");
            }
        }else{
            if(!"toggle".equals(op))throw new IllegalArgumentException("Invalid mod operation");
            ModManager.FileModEntry entry=null;
            for(ModManager.FileModEntry e:files(c,group))if(e.name.equals(target.name)){entry=e;break;}
            if(entry==null||entry.enabled!=target.enabled)throw new IllegalStateException("Inventory changed; refresh first");
            if(entry.isJPatch)throw new IllegalArgumentException("Use JPatch controls");
            boolean enabled=bool(args,"enabled");
            if(enabled&&!entry.abiCompatible)throw new IllegalArgumentException("Incompatible ABI");
            renameEnabled(root(c,group),target.name,enabled);
        }
        return snapshot(c,args);
    }
    static String checkedJPatchValue(ModManager.JPatchOption option,boolean enable){
        if(!option.fromKnownCatalog||!option.isBoolean||(!option.safeForSamp&&enable))
            throw new IllegalArgumentException("Option conflicts with SA-MP or is unsupported");
        return enable?"1":"0";
    }
    private static void verifyJPatch(Context c,ModManager.JPatchOption option,String expected)throws Exception{
        File file=ModManager.getJPatchConfigFile(c);
        directChild(ModManager.getAmlConfigsDir(c),file.getName());
        if(!file.isFile())throw new IllegalStateException("JPatch config not verified");
        IniDocument doc=IniDocument.load(file);
        boolean found=false;
        for(Map<String,String> section:doc.sections.values())for(Map.Entry<String,String> item:section.entrySet())
            if(item.getKey().equalsIgnoreCase(option.key)){
                found=true;if(!expected.equals(item.getValue()))throw new IllegalStateException("JPatch config not verified");
            }
        if(!found)throw new IllegalStateException("JPatch config not verified");
    }
    JSONObject jpatch(Context c,JSONObject args)throws Exception{
        if(!"jpatch".equals(group(args)))throw new IllegalArgumentException("Invalid JPatch group");
        String op=args.getString("op");
        directChild(ModManager.getAmlConfigsDir(c),ModManager.getJPatchConfigFile(c).getName());
        List<ModManager.JPatchOption> options=ModManager.loadJPatchOptions(c);
        if("option".equals(op)){
            ModManager.JPatchOption selected=null;
            for(ModManager.JPatchOption o:options)if(o.fromKnownCatalog&&o.key.equals(args.optString("key")))selected=o;
            if(selected==null)throw new IllegalArgumentException("Unknown JPatch option");
            String value=checkedJPatchValue(selected,bool(args,"enabled"));
            ModManager.saveJPatchOption(c,selected.section,selected.key,value);verifyJPatch(c,selected,value);
        }else if("preset".equals(op)){
            if(!bool(args,"confirmed"))throw new IllegalArgumentException("Confirmation required");
            ModManager.applyJPatchSampSafePreset(c);
            for(ModManager.JPatchOption o:options)if(o.fromKnownCatalog)verifyJPatch(c,o,o.defaultSafeValue);
        }else if("master".equals(op)){
            boolean enabled=bool(args,"enabled");
            if(!bool(args,"confirmed"))throw new IllegalArgumentException("Confirmation required");
            List<ModManager.FileModEntry> binaries=new ArrayList<>();
            for(ModManager.FileModEntry e:ModManager.listAmlPlugins(c))if(e.isJPatch)binaries.add(e);
            if(binaries.size()!=1)throw new IllegalStateException("Exactly one JPatch binary required");
            ModManager.FileModEntry e=binaries.get(0);
            if(enabled&&!e.abiCompatible)throw new IllegalArgumentException("Incompatible ABI");
            if(enabled){
                // Reject known conflicting options rather than silently modifying user config.
                for(ModManager.JPatchOption o:ModManager.loadJPatchOptions(c))
                    if(o.fromKnownCatalog&&!o.safeForSamp&&ModManager.parseIniBool(o.value,false))
                        throw new IllegalStateException("Apply the SA-MP preset or disable conflicting options first");
            }
            Map<String,Object> update=new LinkedHashMap<>();update.put("jpatch_enabled",enabled);
            if(enabled)update.put("aml_scripts",true);
            JSONObject before=disk(c);Map<String,Object> rollback=new LinkedHashMap<>();
            for(String key:update.keySet())rollback.put(key,before.getBoolean(key));
            File renamed=renameEnabled(root(c,"aml_scripts"),e.name,enabled);
            try{ClientSettings.updateBatchSync(c,update);verifyFlags(c,update);}
            catch(Exception error){
                try{renameEnabled(root(c,"aml_scripts"),renamed.getName(),e.enabled);ClientSettings.updateBatchSync(c,rollback);}
                catch(Exception ignored){}
                throw new IllegalStateException("JPatch change not verified; refresh and inspect");
            }
        }else throw new IllegalArgumentException("Invalid JPatch operation");
        return snapshot(c,args);
    }
}
