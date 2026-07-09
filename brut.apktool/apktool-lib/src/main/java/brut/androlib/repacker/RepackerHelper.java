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
 * RepackerHook核心入口
 * @Author: AngelToms
 * 
 */
package brut.androlib.repacker;

import java.io.File;
import java.io.IOException;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;

import brut.androlib.Config;
import brut.androlib.exceptions.AndrolibException;
import brut.androlib.meta.ApkInfo;
import brut.common.Log;
import brut.directory.Directory;
import brut.directory.DirectoryException;

public class RepackerHelper {
    private static final String TAG = "RepackerHelper";

    public static final String REPACKER_HOOK_APPLICATION = "com.angeltoms.repacker.RepackerApplication";

    public static final String REPACKER_LIB_DIR = "lib";
    public static final String REPACKER_DEX_DIR = "dex";
    public static final String REPACKER_CERT_FILE = "cert/CERT.RSA";

    public static final String REPACKER_DEX_FILE_NAME = "classes.dex";
    public static final String REPACKER_DEFAULT_SAMLI_FILE_NAME = "smali";
    public static final String REPACKER_LIB_FILE_NAME = "librepacker_hook.so";

    private final ApkInfo mApkInfo;
    private final Config mConfig;

    // 待替换签名，签名必须保存在cert/CERT.RSA中
    private String mNewSignature;
    // 待替换包名
    private String mNewPackageName;
    // mAppDir = aInfo.sourceDir;
    // mResDir = aInfo.uid == myUid ? aInfo.sourceDir : aInfo.publicSourceDir;
    // 读LoadedApk源码：
    // 通常情况下下面属性都是相同的
    // LoadedApk.mAppDir = aInfo.sourceDir;
    // LoadedApk.mResDir = aInfo.sourceDir;
    // 因此我们这里仅保留一个参数即可，只要有，就全部替换
    private String mNewSourceDir;

    private File mBaseDir;
    private int mOriginalDexCount;
    private int mMaxDexIndex;

    private String mApplicationName;

    public RepackerHelper(ApkInfo apkInfo, Config config, String applicationName) {
        mApkInfo = apkInfo;
        mConfig = config;

        mApplicationName = applicationName;

        mNewSignature = null;

        mNewPackageName = mConfig.getReapckerPackageName();
        mNewSourceDir = mConfig.getReapckerSourceDir();

        mOriginalDexCount = 0;
        mMaxDexIndex = 1;
        mBaseDir = mApkInfo.getApkFile().getAbsoluteFile().getParentFile().getParentFile();

        if (mConfig.isReapckerEnabled()) {
            Log.i(TAG, "Apktool base dir: " + mBaseDir.getPath());
            Log.i(TAG, "Config package name: " + mNewPackageName + ", source dir: " + mNewSourceDir);
        }

        try {
            initOriginDexCount();
            parseSignatureFromCert();
        } catch (AndrolibException e) {
            throw new RuntimeException("Failed to parse signature from CERT.RSA: " + e.getMessage(), e);
        }
    }

    /**
     * 签名解析
     * 
     * @throws AndrolibException
     */
    private void parseSignatureFromCert() throws AndrolibException {
        Log.d(TAG, "Parsed signature from CERT.RSA");
        File certFile = new File(mBaseDir, REPACKER_CERT_FILE);
        if (!Files.exists(certFile.toPath())) {
            throw new AndrolibException("No CERT.RSA found in the cert dir.");
        }

        try {
            SignatureUtils signatureUtils = SignatureUtils.parseCert(certFile.getAbsolutePath());
            mNewSignature = signatureUtils.toCharsString();
            Log.d(TAG, "Parsed signature from CERT.RSA: " + mNewSignature);
        } catch (Exception ex) {
            throw new AndrolibException("Failed to parse signature from CERT.RSA: ", ex);
        }
    }

    /**
     * 解析原包dex数目，获取下一个dex索引
     * 
     * @throws AndrolibException
     */
    public void initOriginDexCount() throws AndrolibException {
        if (!mApkInfo.hasSources()) {
            mMaxDexIndex = 0;
            return;
        }

        try {
            Directory in = mApkInfo.getApkFile().getDirectory();

            for (String fileName : in.getFiles(true)) {
                if (fileName.startsWith("classes") && fileName.endsWith(".dex")) {
                    Log.i(TAG, "Found original dex file: " + fileName);
                    mOriginalDexCount++;
                    // Update the maximum dex index
                    if (fileName.equals("classes.dex")) {
                        continue; // classes.dex is considered as index 0, so we skip it for max index calculation
                    }

                    try {
                        int dexIndex = Integer.parseInt(fileName.substring(7, fileName.length() - 4));
                        if (dexIndex > mMaxDexIndex) {
                            mMaxDexIndex = dexIndex;
                        }
                    } catch (NumberFormatException e) {
                        Log.e(TAG, "Invalid dex file name format: " + fileName);
                    }
                }
            }

            mMaxDexIndex++; // Increment max index to get the next available index for new dex files
            Log.d(TAG, "Max dex count index: " + mMaxDexIndex);
        } catch (DirectoryException ex) {
            throw new AndrolibException("Init origin dex count fail", ex);
        }
        Log.d(TAG, "Original dex count: " + mOriginalDexCount);
    }

    public boolean hasLibs() throws AndrolibException {
        if (mApkInfo.getApkFile() == null) {
            return false;
        }
        try {
            return mApkInfo.getApkFile().getDirectory().containsDir("lib");
        } catch (DirectoryException ex) {
            throw new AndrolibException(ex);
        }
    }

    public boolean hasLibArmeabiV7a() throws AndrolibException {
        if (!hasLibs()) {
            return false;
        }

        if (mApkInfo.getApkFile() == null) {
            return false;
        }
        try {
            return mApkInfo.getApkFile().getDirectory().containsDir("lib/armeabi-v7a");
        } catch (DirectoryException ex) {
            throw new AndrolibException(ex);
        }
    }

    public boolean hasLibArm64V8a() throws AndrolibException {
        if (!hasLibs()) {
            return false;
        }

        if (mApkInfo.getApkFile() == null) {
            return false;
        }
        try {
            return mApkInfo.getApkFile().getDirectory().containsDir("lib/arm64-v8a");
        } catch (DirectoryException ex) {
            throw new AndrolibException(ex);
        }
    }

    public void copyRepackerLibs(File outDir) throws AndrolibException {
        File libDir = new File(outDir, REPACKER_LIB_DIR);
        File armV7aDir = null;
        File arm64V8aDir = null;

        boolean haslibs = hasLibs();
        boolean hasArmV7a = hasLibArmeabiV7a();
        boolean hasArm64 = hasLibArm64V8a();

        Log.d(TAG, "There are hasLibs: " + haslibs + ", hasArmV7a: " + hasArmV7a + ", hasArm64: " + hasArm64);

        // no lib, create and only armv7a
        // has armeabi-v7a, only copy v7a
        // has both, copy both
        // has arm64-v8a, only copy arm64-v8a
        Log.i(TAG, "Copying repacker lib ...");

        try {
            if (!haslibs) {
                if (!libDir.mkdir()) {
                    throw new AndrolibException("Create lib dir failed: " + libDir.getAbsolutePath());
                }
            }

            // only create armeabi-v7a, if both not exist, to make sure repacker lib can be
            // loaded in most devices
            if (!hasArmV7a && !hasArm64) {
                armV7aDir = new File(libDir, "armeabi-v7a");
                if (!armV7aDir.mkdir()) {
                    throw new AndrolibException("Create armeabi-v7a dir failed: " + armV7aDir.getAbsolutePath());
                }
            }

            if (hasArmV7a || (!hasArmV7a && !hasArm64)) {
                armV7aDir = new File(libDir, "armeabi-v7a");
                File libArmFile = new File(mBaseDir, REPACKER_LIB_DIR + "/armeabi-v7a/" + REPACKER_LIB_FILE_NAME);

                Log.d(TAG, "Lib from " + libArmFile.getPath() + " to "
                        + armV7aDir.getPath());

                Files.copy(libArmFile.toPath(), new File(armV7aDir, libArmFile.getName()).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);

            }

            if (hasArm64) {
                arm64V8aDir = new File(libDir, "arm64-v8a");
                File libArm64File = new File(mBaseDir, REPACKER_LIB_DIR + "/arm64-v8a/" + REPACKER_LIB_FILE_NAME);
                Log.d(TAG, "Lib64 from " + libArm64File.getCanonicalPath() + ", to "
                        + arm64V8aDir.getCanonicalPath());
                Files.copy(libArm64File.toPath(), new File(arm64V8aDir, libArm64File.getName()).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new AndrolibException(ex);
        }
    }

    public String getNewPackageName() {
        return mNewPackageName;
    }

    public void setNewPackageName(String newPackageName) {
        this.mNewPackageName = newPackageName;
    }

    public String getNewSourceDir() {
        return mNewSourceDir;
    }

    public void setNewSourceDir(String newSourceDir) {
        this.mNewSourceDir = newSourceDir;
    }

    public String getNewSignature() {
        return mNewSignature;
    }

    public String getNewSmaliName() {
        if (mMaxDexIndex == 0) {
            return REPACKER_DEFAULT_SAMLI_FILE_NAME;
        }
        return "smali_classes" + mMaxDexIndex;
    }

    public String getNewDexName() {
        if (mMaxDexIndex == 0) {
            return REPACKER_DEX_FILE_NAME;
        }
        return "classes" + mMaxDexIndex + ".dex";
    }

    public File getBaseDir() {
        return mBaseDir;
    }

    public String getBaseDirPath() {
        return mBaseDir.toPath().toString();
    }

    public File getRepackerDexFile() {
        return new File(mBaseDir, REPACKER_DEX_DIR + "/classes.dex");
    }

    public void setApplicationName(String application) {
        this.mApplicationName = application;
    }

    public String getApplicationName() {
        return mApplicationName;
    }

    public Config getConfig() {
        return mConfig;
    }

    public boolean isReapckerEnabled() {
        return mConfig.isReapckerEnabled();
    }

    public void updateApplicationName() {
        if (mConfig.isReapckerEnabled()) {
            Log.i(TAG, "Decoding manifest package name: "
                    + mApkInfo.getApkPackageName());
        }
        this.mApplicationName = mApkInfo.getResourcesInfo().getApplicationName();
    }
}
