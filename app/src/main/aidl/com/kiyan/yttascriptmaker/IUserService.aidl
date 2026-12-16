package com.kiyan.yttascriptmaker;

interface IUserService {
    void destroy() = 57320;
    void exit() = 1;
    String scanHeroCodes(String keyword) = 2;
    String scanAssets(String srcId) = 3;
    String createScriptZip(String outName, String srcId, String dstId, boolean incArt, boolean incAudio, boolean incUi) = 4;
}
