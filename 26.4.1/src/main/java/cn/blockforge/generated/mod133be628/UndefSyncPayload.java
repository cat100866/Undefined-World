package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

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
