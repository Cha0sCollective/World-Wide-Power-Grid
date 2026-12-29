package org.cha0scollective.wwpg.extension;
public final class WalkApi {
    private WalkApi(){}
    public static boolean noSavedOwners(net.minecraft.server.level.ServerLevel level){
        return ApiTerminalIdentities.get(level).owners().isEmpty();
    }
}
