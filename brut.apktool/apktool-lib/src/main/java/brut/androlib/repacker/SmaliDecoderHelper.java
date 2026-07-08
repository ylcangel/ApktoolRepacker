/*
 *  Copyright (C) 2010 Ryszard Wiśniewski <brut.alll@gmail.com>
 *  Copyright (C) 2010 Connor Tumbleson <connor.tumbleson@gmail.com>
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       https://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

/**
 * 修改smali和插入smali核心实现
 * @Author: AngelToms
 * 
 */
package brut.androlib.repacker;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.ArrayList;
import java.util.Collections;

import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.dexbacked.ZipDexContainer;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.MethodParameter;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction10x;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.rewriter.ClassDefRewriter;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.util.MethodUtil;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;

import brut.androlib.exceptions.AndrolibException;
import brut.androlib.smali.SmaliDecoder;
import brut.common.Log;

/**
 * 库 用途
 * dexlib2 读取、修改、写回 dex（真正干活）
 * baksmali 把 dex 输出成 smali 文本，供人阅读
 * smali 把 smali 文本重新编译成 dex
 * SmaliDecoderHelper
 */
public class SmaliDecoderHelper extends SmaliDecoder {
    private static final String TAG = "SmaliDecoderHelper";

    public static final String REPACKER_HOOK_APPLICATION_CLASS_NAME = "Lcom/angeltoms/repacker/RepackerApplication;";
    public static final String REPACKER_HOOK_APPLICATION_METHOD_NAME = "attachBaseContext";
    public static final String REPACKER_HOOK_APPLICATION_FIELD_NAME = "signature";

    public static final String REPACKER_HOOK_SIGNATURE_CLASS_NAME = "Lcom/angeltoms/repacker/impl/HookSignature;";
    public static final String REPACKER_HOOK_SIGNATURE_CLASS_FIELD_NAME = "sMockSignature";
    public static final String REPACKER_HOOK_SIGNATURE_CLASS_METHOD_NAME = "hookSignatureNoContext";

    public static final String REPACKER_HOOK_APPLICATIONINFO_CLASS_NAME = "Lcom/angeltoms/repacker/impl/ReplacePackageInfo;";
    public static final String REPACKER_HOOK_APPLICATIONINFO_METHOD_PKG_NAME = "replacePkgName";
    public static final String REPACKER_HOOK_APPLICATIONINFO_METHOD_AINFO_NAME = "replaceAinfoSourceDir";

    public static final String REPACKER_HOOK_ADD_NEW_METHOD_NAME = "repackerHook";

    public static final String REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE = "Landroid/content/Context;";

    private RepackerHelper mRepackerHelper;

    public SmaliDecoderHelper(File apkFile, RepackerHelper repackerHelper) throws AndrolibException {
        super(apkFile, repackerHelper.getConfig().isBaksmaliDebugMode());

        this.mRepackerHelper = repackerHelper;
    }

    /**
     * 完成类目到smali类签名的转换
     * 
     * @param className
     * @return
     */
    public static String convertToSmaliSignature(String className) {
        if (className == null || className.trim().isEmpty()) {
            return "";
        }
        // 1. 将包名中的 "." 替换为 "/"
        String replaced = className.replace('.', '/');
        // 2. 拼接 Smali 类签名的开头 'L' 和结尾 ';'
        return "L" + replaced + ";";
    }

    @Override
    public void decode(String dexName, File outDir) throws AndrolibException {
        try {
            // Fetch the requested dex file from the dex container.
            ZipDexContainer.DexEntry<DexBackedDexFile> dexEntry = mDexContainer.getEntry(dexName);
            if (dexEntry == null) {
                throw new AndrolibException("Could not find file: " + dexName);
            }

            // Add the requested dex file.
            Map<Integer, DexBackedDexFile> dexFiles = new TreeMap<>();
            dexFiles.put(1, dexEntry.getDexFile());

            // Add additional dex files if it's a multi-dex container.
            for (String dexEntryName : mDexContainer.getDexEntryNames()) {
                if (dexEntryName.equals(dexName)) {
                    continue;
                }

                String prefix = dexName + "/";
                if (!dexEntryName.startsWith(prefix)) {
                    continue;
                }

                int dexNum;
                try {
                    dexNum = Integer.parseInt(dexEntryName.substring(prefix.length()));
                } catch (NumberFormatException ignored) {
                    continue;
                }
                if (dexNum > 1) {
                    dexFiles.put(dexNum, mDexContainer.getEntry(dexEntryName).getDexFile());
                }
            }

            // Decode the dex files into separate folders.
            for (Map.Entry<Integer, DexBackedDexFile> entry : dexFiles.entrySet()) {
                int dexNum = entry.getKey();
                DexBackedDexFile dexFile = entry.getValue();

                if (dexFile.supportsOptimizedOpcodes()) {
                    throw new AndrolibException("Cannot disassemble an odex file without deodexing it: " + dexName);
                }

                String dirName = "smali";
                if (dexNum > 1 || !dexName.equals("classes.dex")) {
                    dirName += "_" + dexName.substring(0, dexName.lastIndexOf('.')).replace('/', '@');
                    if (dexNum > 1) {
                        dirName += dexNum;
                    }
                }

                if (mRepackerHelper.isReapckerEnabled()) {
                    DexBackedDexFile nDexFile = modifyDexByDexRwriter(dexFile);
                    decodeFile(nDexFile, new File(outDir, dirName));
                } else {
                    decodeFile(dexFile, new File(outDir, dirName));
                }
            }

            mDexFiles.add(dexName);
        } catch (IOException ex) {
            throw new AndrolibException("Could not baksmali file: " + dexName, ex);
        }
    }

    /**
     * 修改dexfile, 仅针对Application
     * 
     * @param inputDex
     * @return
     * @throws AndrolibException
     */
    @SuppressWarnings("null")
    public DexBackedDexFile modifyDexByDexRwriter(DexBackedDexFile inputDex) throws AndrolibException {
        DexRewriter dexRewriter = null;
        try {
            // attachBaseContext(Context base) 拥有两个参数，第一个this(p0), 第二个base(p1)
            // 寄存器排列：
            // local 寄存器在前面，一般用vn表示
            // this和参数在后面，一般用pn表示
            // 总寄存器数目出去参数寄存器数据等于本地寄存器数目，registerCount - paramRegisterCount = local register
            // count
            // 本地寄存器排在前，参数寄存器拍在后， |v0|v1 ....vn|p0|p1 ... pn|
            // local参数未知， 如果local参数 > 1，我们可以借助v0来完成hook函数的参数传递， hook函数都是静态的，最多传一个参数
            // 插入的原opcode寄存器排位不会受到影响;
            // 但， 对于本地参数为0的情况，就比较复杂了；如果我们把寄存器数目加+1， 寄存器状态会变成如下：
            // +----+ +---+
            // | v0 | | v0 |
            // +----+ +---+
            // | p0 | | p0 |
            // +----+ +----+
            // | p1 |
            // +----+
            // 这样导致传入参数后移， 原opcode将受到影响，除非我们遍历所有指令去修正寄存器索引，但实现复杂
            // 因此，我们构造一个函数repackerHook(Context base)
            // 一切参数传递都在repackerHook内完成，最后在attachBaseContext的第一行插入repackerHook，
            // opcode类型 invoke-virtual {p0, p1} ,
            // Lxxxxx/xxxx/xxApplication;->(Landroid/content/Context;)V
            // 这样就省去了修复寄存器，也不会影响插入后续代码的寄存器排位
            dexRewriter = new DexRewriter(
                    new RewriterModule() {
                        @Override
                        public Rewriter<ClassDef> getClassDefRewriter(Rewriters rewriters) {
                            return new ClassDefRewriter(rewriters) {
                                @Override
                                public ClassDef rewrite(ClassDef classDef) {
                                    List<Method> methods = new ArrayList<>();
                                    ClassDef rewrittenClassDef = super.rewrite(classDef);

                                    String clazz = rewrittenClassDef.getType();
                                    String needClass = REPACKER_HOOK_APPLICATION_CLASS_NAME;

                                    if (mRepackerHelper.getApplicationName() != null) {
                                        needClass = convertToSmaliSignature(mRepackerHelper.getApplicationName());
                                    }

                                    if (clazz.equals(needClass)) {
                                        Log.d(TAG, "Need modify class name: " + clazz);

                                        boolean isMethodAttachBaseContextExist = false;
                                        for (Method m : rewrittenClassDef.getMethods()) {
                                            Log.d(TAG, "Method name: " + m.getName());
                                            if (m.getName().equals(REPACKER_HOOK_APPLICATION_METHOD_NAME)) {
                                                isMethodAttachBaseContextExist = true; // 不添加，稍后修改
                                            } else {
                                                methods.add(m);
                                            }
                                        }

                                        Method repackerHookMethod = makeReapckerHookMethod();
                                        methods.add(repackerHookMethod);

                                        // attachBaseContext不存在就给它创建
                                        // 同时直接插入hook代码
                                        if (!isMethodAttachBaseContextExist) {
                                            Method attachBaseContextMethod = makeAppAttachBaseContextMethod();
                                            Method injectAttachBaseMethod = injectAttachBaseContext(
                                                    attachBaseContextMethod);
                                            methods.add(injectAttachBaseMethod);
                                        }

                                        // 处理原attachBaseContext，原xxxApplication包含此方法
                                        for (Method method : rewrittenClassDef.getMethods()) {
                                            if (method.getName().equals(REPACKER_HOOK_APPLICATION_METHOD_NAME)) {
                                                Method injectAttachBaseMethod = injectAttachBaseContext(method);
                                                methods.add(injectAttachBaseMethod);
                                                break;
                                            }
                                        }

                                        return new ImmutableClassDef(rewrittenClassDef.getType(),
                                                rewrittenClassDef.getAccessFlags(),
                                                rewrittenClassDef.getSuperclass(),
                                                rewrittenClassDef.getInterfaces(),
                                                rewrittenClassDef.getSourceFile(),
                                                rewrittenClassDef.getAnnotations(),
                                                rewrittenClassDef.getFields(),
                                                methods);
                                    }
                                    // 没命中直接返回
                                    return rewrittenClassDef;
                                }
                            };
                        }
                    });

            DexFile outputDex = dexRewriter.getDexFileRewriter().rewrite(inputDex);
            return dexFile2DexBackedDexFile(outputDex);
        } catch (Exception e) {
            throw new AndrolibException("Failed to re write dex file", e);
        }
    }

    /**
     * 1、原包不包含Application，我们帮它添加一个新的Application， 即repacker
     * dex包含的RepackerApplication，同时修改AndroidManifext.xml
     * 2、原包存在Application，我们仅需要把repacker dex 插入即可；repacker dex里的Application无需修改，
     * 此时需要修改原包的Application
     * 3、原包存在Application，但是不存在Application.attachBaseContext方法，我们需要先添加此方法
     * 
     * 插入hook代码：
     * 此时原包已经包含Application（无论是自带的还是我们插入的）同时包含Application.attachBaseContext，此时可以添加hook代码
     * 为简单操作而不影响寄存器数目和后续指令引用寄存器索引值，我们新添加一个静态方法，接着在attachBaseContext方法第一行调用这个方法
     * 
     * @param outDir
     * @throws AndrolibException
     */
    public void modifyRepackerDex(File dexFile, File outDir) throws AndrolibException {
        Log.d(TAG, "Dex file path: " + dexFile.getPath());
        Opcodes opcodes = Opcodes.getDefault();
        DexBackedDexFile inputDex = null;

        try {
            inputDex = DexFileFactory.loadDexFile(dexFile, opcodes);
            File outputDexPath = new File(outDir, mRepackerHelper.getNewSmaliName());

            // 如果原包存在Application无需改动repacker dex内Application
            if (mRepackerHelper.getApplicationName() != null) {
                decodeFile(inputDex, outputDexPath);
            } else {
                Log.i(TAG, "Modifying repacker dex ...");
                DexBackedDexFile dexBackedDexFile = modifyDexByDexRwriter(inputDex);
                decodeFile(dexBackedDexFile, outputDexPath);
            }

            mDexFiles.add(mRepackerHelper.getNewDexName());
        } catch (Exception e) {
            throw new AndrolibException("Failed to modify repacker dex file", e);
        }
    }

    @SuppressWarnings("null")
    private DexBackedDexFile dexFile2DexBackedDexFile(DexFile dexFile) throws AndrolibException {
        MemoryDataStore memoryStore = new MemoryDataStore();
        try {
            DexPool.writeTo(memoryStore, dexFile);
        } catch (Exception e) {
            throw new AndrolibException("Write to memroy data source fail", e);
        }

        byte[] dexBytes = memoryStore.getData();
        Opcodes opcodes = dexFile.getOpcodes();

        return new DexBackedDexFile(opcodes, dexBytes);
    }

    @SuppressWarnings("null")
    private Method injectAttachBaseContext(Method method) {
        List<Instruction> instList = new ArrayList<>();

        MethodImplementation oldImpl = method.getImplementation();
        int oldRegisterCount = oldImpl.getRegisterCount();

        int parameterCount = MethodUtil.getParameterRegisterCount(method);

        Log.d(TAG, "parameterCount : " + parameterCount + ", register count: "
                + oldRegisterCount);

        instList.addAll(makeInjectAttachBaseContextInstruction(oldImpl));

        for (Instruction ins : oldImpl.getInstructions()) {
            instList.add(ins);
        }

        // 全部逻辑均是在方法体的最前面插入opcode，没有优先顺序
        ImmutableMethodImplementation newImpl = new ImmutableMethodImplementation(
                oldImpl.getRegisterCount(), // 不改变原有寄存器数目
                instList,
                oldImpl.getTryBlocks(),
                oldImpl.getDebugItems());

        return new ImmutableMethod(
                method.getDefiningClass(),
                method.getName(),
                method.getParameters(),
                method.getReturnType(),
                method.getAccessFlags(),
                method.getAnnotations(),
                method.getHiddenApiRestrictions(),
                newImpl);
    }

    /**
     * 没有attachBaseContext(Context base) 函数就构建一个
     * 
     * @return
     */
    @SuppressWarnings("null")
    private Method makeAppAttachBaseContextMethod() {
        List<Instruction> instList = new ArrayList<>();
        int regCount = 2; // p0, p1
        int paramThisRegIndex = 0; // p0, this
        int paramContextRegIndex = 1; // p1

        List<String> paramStrings = new ArrayList<>();
        paramStrings.add(REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE);

        Instruction35c inst = new BuilderInstruction35c(Opcode.INVOKE_SUPER,
                regCount,
                paramThisRegIndex,
                paramContextRegIndex,
                0,
                0,
                0,
                new ImmutableMethodReference("Landroid/app/Application;",
                        REPACKER_HOOK_APPLICATION_METHOD_NAME,
                        paramStrings,
                        "V"));

        instList.add(inst);
        instList.add(new BuilderInstruction10x(Opcode.RETURN_VOID));

        List<MethodParameter> params = new ArrayList<>();
        ImmutableMethodParameter param1 = new ImmutableMethodParameter(REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE,
                null, "base");

        params.add(param1);

        ImmutableMethodImplementation newImpl = new ImmutableMethodImplementation(
                regCount,
                instList,
                null,
                null);

        String defString = convertToSmaliSignature(mRepackerHelper.getApplicationName());
        return new ImmutableMethod(
                defString,
                REPACKER_HOOK_APPLICATION_METHOD_NAME,
                params,
                "V",
                AccessFlags.PROTECTED.getValue(),
                null,
                null,
                newImpl);
    }

    /**
     * 创建一个方法
     * public static void repackerHook(Context context) {
     * HookSignature.sMockSignature = newSignatrue;
     * HookSignature.hookSignatureNoContext();
     * // 以下两行视情况定
     * ReplacePackageInfo.replacePkgName(context, "com.xx");
     * ReplacePackageInfo.replaceAinfoSourceDir(context,"/data/app/xxx/base.apk");
     * }
     * 
     * @return
     */
    @SuppressWarnings("null")
    private Method makeReapckerHookMethod() {
        List<Instruction> instList = new ArrayList<>();
        // static 方法，不需要this，因此p0即参数
        int regCount = 2; // v0, p0
        int localRegIndex = 0; // v0
        int paramContextRegIndex = 1; // p1
        // HookSignature.sMockSignature = newSignatrue;
        Instruction21c inst1 = new BuilderInstruction21c(Opcode.CONST_STRING,
                localRegIndex,
                new ImmutableStringReference(mRepackerHelper.getNewSignature()));

        Instruction21c inst2 = new BuilderInstruction21c(Opcode.SPUT_OBJECT,
                localRegIndex,
                new ImmutableFieldReference(
                        REPACKER_HOOK_SIGNATURE_CLASS_NAME,
                        REPACKER_HOOK_SIGNATURE_CLASS_FIELD_NAME,
                        "Ljava/lang/String;"));

        instList.add(inst1);
        instList.add(inst2);

        // HookSignature.hookSignatureNoContext();
        Instruction35c inst3 = new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                0, 0, 0, 0, 0, 0,
                new ImmutableMethodReference(REPACKER_HOOK_SIGNATURE_CLASS_NAME,
                        REPACKER_HOOK_SIGNATURE_CLASS_METHOD_NAME,
                        Collections.emptyList(),
                        "Z"));
        instList.add(inst3);

        List<String> paramStrings = new ArrayList<>();
        paramStrings.add(REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE);
        paramStrings.add("Ljava/lang/String;");

        if (mRepackerHelper.getNewPackageName() != null) {
            // ReplacePackageInfo.replacePkgName(base, "com.xx");
            Instruction21c inst4 = new BuilderInstruction21c(Opcode.CONST_STRING,
                    localRegIndex,
                    new ImmutableStringReference(mRepackerHelper.getNewPackageName()));

            // 这里p0|v0代表this, p1|v1代表传入的参数context
            Instruction35c inst5 = new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                    2, paramContextRegIndex/* context */, localRegIndex/* pkgName */ ,
                    0, 0, 0,
                    new ImmutableMethodReference(REPACKER_HOOK_APPLICATIONINFO_CLASS_NAME,
                            REPACKER_HOOK_APPLICATIONINFO_METHOD_PKG_NAME,
                            paramStrings,
                            "V"));

            instList.add(inst4);
            instList.add(inst5);
        }

        if (mRepackerHelper.getNewSourceDir() != null) {
            // ReplacePackageInfo.replaceAinfoSourceDir(base,"/data/app/xxx/base.apk");

            Instruction21c inst6 = new BuilderInstruction21c(Opcode.CONST_STRING,
                    localRegIndex,
                    new ImmutableStringReference(mRepackerHelper.getNewSourceDir()));

            // 这里p0|v0代表this, p1|v1代表传入的参数context
            Instruction35c inst7 = new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                    2, paramContextRegIndex/* context */, localRegIndex/* sourceDir */ ,
                    0, 0, 0,
                    new ImmutableMethodReference(REPACKER_HOOK_APPLICATIONINFO_CLASS_NAME,
                            REPACKER_HOOK_APPLICATIONINFO_METHOD_AINFO_NAME,
                            paramStrings,
                            "V"));

            instList.add(inst6);
            instList.add(inst7);
        }

        // return void
        Instruction10x inst8 = new BuilderInstruction10x(Opcode.RETURN_VOID);
        instList.add(inst8);

        ImmutableMethodImplementation newImpl = new ImmutableMethodImplementation(
                regCount,
                instList,
                null,
                null);

        String defineClass = REPACKER_HOOK_APPLICATION_CLASS_NAME;
        if (mRepackerHelper.getApplicationName() != null) {
            defineClass = convertToSmaliSignature(mRepackerHelper.getApplicationName());
        }

        List<MethodParameter> params = new ArrayList<>();
        ImmutableMethodParameter param1 = new ImmutableMethodParameter(REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE,
                null, "context");

        params.add(param1);

        return new ImmutableMethod(
                defineClass,
                REPACKER_HOOK_ADD_NEW_METHOD_NAME,
                params,
                "V",
                AccessFlags.PUBLIC.getValue() | AccessFlags.STATIC.getValue(),
                null,
                null,
                newImpl);

    }

    /**
     * 在xxxApplication.attachBaseContext(Context base)指令最前面插入
     * xxApplication.repackerHook(Context context)
     * 
     * @param method
     * @return
     */
    @SuppressWarnings("null")
    private List<Instruction> makeInjectAttachBaseContextInstruction(MethodImplementation method) {
        List<Instruction> instList = new ArrayList<>();
        // 寄存器排列：
        // local 寄存器在前面，一般用vn表示
        // this和参数在后面，一般用pn表示
        // 总寄存器数目出去参数寄存器数据等于本地寄存器数目，registerCount - paramRegisterCount = local register
        // count
        // 本地寄存器排在前，参数寄存器拍在后， |v0|v1 ....vn|p0|p1 ... pn|
        // 寄存器从下标0开始
        int paramContextRegIndex = method.getRegisterCount() - 1; // p1, attachBaseContext 仅两个参数： p0:this, p1:base
        String classType = REPACKER_HOOK_APPLICATION_CLASS_NAME;

        if (mRepackerHelper.getApplicationName() != null) {
            classType = convertToSmaliSignature(mRepackerHelper.getApplicationName());
        }

        List<String> paramStrings = new ArrayList<>();
        paramStrings.add(REPACKER_HOOK_SMALI_CONTEXT_SIGNATRUE);

        // xxApplication.repackerHook(Context context)
        Instruction35c inst1 = new BuilderInstruction35c(Opcode.INVOKE_STATIC,
                1, paramContextRegIndex, 0, 0, 0, 0,
                new ImmutableMethodReference(classType,
                        REPACKER_HOOK_ADD_NEW_METHOD_NAME,
                        paramStrings,
                        "V"));

        instList.add(inst1);

        return instList;
    }
}
