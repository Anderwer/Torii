package com.winlator.torii;

import com.winlator.torii.compat.ToriiEvbArchive;

import java.io.File;

/**
 * Enigma Virtual Box 打包 exe 的虚拟文件补全对外入口。
 *
 * <p>部分汉化补丁把翻译后的 {@code AdvHD.arc} 或整套中文脚本/字体嵌在 exe 的 Enigma
 * Virtual Box 虚拟文件系统里；Wine 下虚拟文件读不到，引擎找不到脚本归档就直接退出。
 * 这里按 EVB 格式把虚拟文件里缺失的数据文件解出来（aPLib 分块压缩），放到游戏根目录；
 * 只补缺失文件、不碰 exe/dll。具体格式解析与解压见 {@link ToriiEvbArchive}。
 */
public final class ToriiEnigmaCompat {
    private ToriiEnigmaCompat() {}

    /** 只读 PE 头判断有没有 .enigma1 节。 */
    public static boolean hasEnigma1(File exe) {
        return ToriiEvbArchive.hasEnigma1(exe);
    }

    /** @return 新解出的文件数；不是 EVB 或没有缺失文件时返回 0。 */
    public static int extractMissingFiles(File exe, File outDir) {
        return ToriiEvbArchive.extractMissingFiles(exe, outDir);
    }

    /** 处理根目录独立 EVB 打包的 *.pck，成功后改名为 *.torii-bak。 */
    public static int extractExternalPacks(File gameDir) {
        return ToriiEvbArchive.extractExternalPacks(gameDir);
    }
}
