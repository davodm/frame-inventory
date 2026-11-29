package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.frame.FrameWriteInput.Commercial;
import com.global.ct.frameinventory.frame.FrameWriteInput.ExternalReference;
import com.global.ct.frameinventory.frame.FrameWriteInput.Format;
import com.global.ct.frameinventory.frame.FrameWriteInput.Location;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

record CreateFrameRequest(
        @Size(max = 500) String description,
        @NotNull FrameStatus status,
        @Size(max = 500) String statusReason,
        @Valid Location location,
        @Valid Format format,
        @Valid Commercial commercial,
        List<@NotNull @Valid ExternalReference> externalReferences) {

    FrameWriteInput toCommand() {
        return FrameWriteInput.fromNullableGroups(
                description, status, statusReason, location, format, commercial, externalReferences);
    }
}
