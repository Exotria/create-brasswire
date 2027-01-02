package com.exotria.createbrasswire.registry;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.foreign.ForeignWireInputData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * NeoForge {@code 1.21.1} DataAttachment registrations for zero-mixin writable foreign blocks.
 */
public final class ModAttachments {
    private ModAttachments() {}

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, CreateBrasswire.MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ForeignWireInputData>> FOREIGN_WIRE_INPUTS =
            ATTACHMENT_TYPES.register("foreign_wire_inputs", () ->
                    AttachmentType.serializable(ForeignWireInputData::new).build());

    public static void register(IEventBus modBus) {
        ATTACHMENT_TYPES.register(modBus);
    }
}
