### Apktool
_This is the repository for Apktool. The website is at the [apktool.org](https://github.com/iBotPeaches/apktool.org) repository._

[![CI](https://github.com/iBotPeaches/Apktool/actions/workflows/build.yml/badge.svg)](https://github.com/iBotPeaches/Apktool/actions/workflows/test.yml)
[![Software License](https://img.shields.io/badge/license-Apache%202.0-brightgreen.svg)](https://github.com/iBotPeaches/Apktool/blob/master/LICENSE.md)

Apktool is a tool for reverse engineering third-party, closed, binary, Android apps. It can decode resources to nearly original form and rebuild them after making some modifications; it makes it possible to debug smali code step-by-step. It also makes working with apps easier thanks to project-like file structure and automation of some repetitive tasks such as building apk, etc.

Apktool is **NOT** intended for piracy and other non-legal uses. It could be used for localizing and adding features, adding support for custom platforms, and other GOOD purposes. Just try to be fair with the authors of an app, that you use and probably like.

### Branches
- `main` - Apktool 3.x branch
- `2.x` - Maintenance branch for Apktool 2.x releases

#### Support
- [Project Page](https://apktool.org)
- [#apktool on libera.chat](https://web.libera.chat)

#### Security Vulnerabilities

If you discover a security vulnerability within Apktool, please send an e-mail to Connor Tumbleson at connor.tumbleson(at)gmail.com. All security vulnerabilities will be promptly addressed.

#### Links
- [Downloads](https://bitbucket.org/iBotPeaches/apktool/downloads)
- [Downloads Mirror](https://connortumbleson.com/apktool)
- [How to Build](https://apktool.org/docs/build)
- [Documentation](https://apktool.org/wiki/the-basics/intro)
- [Bug Reports](https://github.com/iBotPeaches/Apktool/issues)
- [Changelog/Information](https://apktool.org/blog)
- [XDA Post](https://forum.xda-developers.com/t/util-dec-2-2020-apktool-tool-for-reverse-engineering-apk-files.1755243/)
- [Source (GitHub)](https://github.com/iBotPeaches/Apktool)
- [Source (Bitbucket)](https://bitbucket.org/iBotPeaches/apktool/)


## Sponsors

Special thanks goes to the following sponsors:

### Sourcetoad
[Sourcetoad](https://sourcetoad.com/) is an award-winning software and app development firm committed to the co-creation of technology solutions that solve complex business problems, delight users, and help our clients achieve their goals.

<a href="https://www.sourcetoad.com" alt="Sourcetoad">
    <picture>
        <img src="https://github.com/ibotpeaches/apktool/raw/main/.github/assets/sponsors/sourcetoad-horizontal.svg">
    </picture>
</a>

### Emerge Tools

[Emerge Tools](https://www.emergetools.com) is a suite of revolutionary products designed to supercharge mobile apps and the teams that build them.

<a href="https://www.emergetools.com" alt="Emerge Tools">
    <picture>
        <source media="(prefers-color-scheme: dark)" srcset="https://github.com/ibotpeaches/apktool/raw/main/.github/assets/sponsors/emerge-tools-vertical-white.svg">
        <source media="(prefers-color-scheme: light)" srcset="https://github.com/ibotpeaches/apktool/raw/main/.github/assets/sponsors/emerge-tools-vertical-black.svg">
        <img src="https://github.com/ibotpeaches/apktool/raw/main/.github/assets/sponsors/emerge-tools-vertical-black.svg">
    </picture>
</a>

## ApktoolReapcker

ApktoolRepacker完全基于Apktool 3.0.2分支构建，在尽量不影响源代码和原功能的基础上添加了一些功能，完成重打包过程中插入hook签名、包名、source路径的功能

### 功能列表
- 原Apk不存在Application，插入com.angeltoms.reapcker.RepackerApplication,同时更新AndroidManifest.xml
- 对Apk在AndroidManifest.xml中注册的Application插入hook代码
  - 判断是否存在attachBaseContext，无则创建一个
  - 插入repackerHook方法，完成
    - 插入签名替换代码（包含签名解析）
    - ApktoolReapcker参数中包含包名，插入替换包名代码
    - ApktoolReapcker参数中包含source路径，插入替换source路径代码
  - 在attachBaseContext函数第一行插入调用repackerHook逻辑
- 设置AndroidManifest.xml的application节点debuggable为true(非必须)
- 插入repacker hook dex和关联lib
- 根build.gradle.kts和apktool-cli/build.gradle.kts稍作修改，使shadowJar编译后jar名为ApktoolRepacker-version.jar
- 解决编译时报中文字符注释映射错误导致编译失败问题
- 去掉apktool-lib//test/brut/androlib/meta/DoNotCompressHieroglyphTest最后两行（项目没有问题），原因在备注中

### 添加文件
添加文件主要集中在apktool-lib//brut/androlib/repacker/目录，文件介绍
- ArrayUtil.java, HexUtil.java, SignatureUtils.java 三个文件负责签名解析(仿android源码，支持v1，v2版签名解析)，目前项目基于android v1版本进行签名解析
- RepackerHelper.java 是功能帮助类
- SmaliDecoderHelper.java是实现构建方法指令的真正实现类
- RepackerTest.java 预留test，未用
  
### 修改的文件
- apktool-cli//Main.java
- apktool-lib//brut/androlib/smali/SmaliDecoder.java
- apktool-lib//brut/androlib/meta/ApkInfo.java
- apktool-lib//brut/androlib/meta/ResourcesInfoInfo.java
- apktool-lib//brut/androlib/res/deocder/MainfestPullEventHandler.java
- apktool-lib//brut/androlib/res/deocder/xml/ResXmlUtils.java
- apktool-lib//brut/androlib/ApkDecoder.java
- apktool-lib//brut/androlib/ApkBuilder.java
- apktool-lib//brut/androlib/Config.java
- apktool-lib//build.gradle.kts
- Apktool-3.0.2/build.gradle.kts

### 编译方法
编译方法完全同apktool，只不过需要使用/gradlew shadowJar 才能生成名为ApktoolRepacker-3.0.2.jar的fat jar，
其他编译方式生成jar名字完全同apktool编译（没有对编译脚本其他部分进行更改）。

### 使用方法
参数
- -e，-e参数用来开启repacker功能，即enable repacker，如果decode时使用了-e参数，build时也必须传递此参数
- -n `<package-name>`, -n参数代表包名
- -S `<source-dir>`, -S参数代表sourceDir
其他参数完全同apktool，另外如果没有开启repacker功能，其执行逻辑完全同未修改过的apktool

### 其他

> 该readme是在保留原readme内容的基础上添加的，了解apktool内容请访问apktool相关网站
>
> 该项目编译的最终jar，需要依赖执行容器repacker，否则只能执行原apktool功能
>
> repacker项目依赖实验性hook项目RepackerHook
> 

### 相关链接
> [ApktoolReapcker](https://github.com/ylcangel/ApktoolRepacker)
>
> [repacker](https://github.com/ylcangel/repacker)
>
> [RepackerHook](https://github.com/ylcangel/RepackerHook)
>
### 关于作者

网络ID: **AngelToms** <br />
邮箱: ylcangel@gmail.com <br />

B站: https://space.bilibili.com/1332269071<br />
github: https://github.com/ylcangel<br />
csdn: https://blog.csdn.net/ylcangel,已不更新<br />



