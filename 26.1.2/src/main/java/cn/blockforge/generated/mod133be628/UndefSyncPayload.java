package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 服务器 → 客户端：同步重力系数、刷怪开关、飞行开关，以及普通世界有没有解锁 */
public record UndefSyncPayload(float gravity, boolean spawnEnabled, boolean flyEnabled,
                               boolean unlocked) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<UndefSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(UndefMod.id("sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, UndefSyncPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.FLOAT, UndefSyncPayload::gravity,
                    ByteBufCodecs.BOOL, UndefSyncPayload::spawnEnabled,
                    ByteBufCodecs.BOOL, UndefSyncPayload::flyEnabled,
                    ByteBufCodecs.BOOL, UndefSyncPayload::unlocked,
                    UndefSyncPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
