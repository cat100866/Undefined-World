package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** 服务器 → 客户端：同步重力系数、刷怪开关、飞行开关，以及普通世界有没有解锁 */
public record UndefSyncPayload(float gravity, boolean spawnEnabled, boolean flyEnabled,
                               boolean unlocked) implements CustomPayload {
    public static final CustomPayload.Id<UndefSyncPayload> ID =
            new CustomPayload.Id<>(UndefMod.id("sync"));

    public static final PacketCodec<RegistryByteBuf, UndefSyncPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.FLOAT, UndefSyncPayload::gravity,
                    PacketCodecs.BOOLEAN, UndefSyncPayload::spawnEnabled,
                    PacketCodecs.BOOLEAN, UndefSyncPayload::flyEnabled,
                    PacketCodecs.BOOLEAN, UndefSyncPayload::unlocked,
                    UndefSyncPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
