package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** 服务器 → 客户端：同步重力系数、刷怪开关和飞行开关，让客户端预测和服务器一致 */
public record UndefSyncPayload(float gravity, boolean spawnEnabled, boolean flyEnabled) implements CustomPayload {
    public static final CustomPayload.Id<UndefSyncPayload> ID =
            new CustomPayload.Id<>(UndefMod.id("sync"));

    public static final PacketCodec<RegistryByteBuf, UndefSyncPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.FLOAT, UndefSyncPayload::gravity,
                    PacketCodecs.BOOLEAN, UndefSyncPayload::spawnEnabled,
                    PacketCodecs.BOOLEAN, UndefSyncPayload::flyEnabled,
                    UndefSyncPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
