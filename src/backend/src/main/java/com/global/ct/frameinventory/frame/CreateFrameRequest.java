package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.frame.FrameRequestFields.Commercial;
import com.global.ct.frameinventory.frame.FrameRequestFields.ExternalReference;
import com.global.ct.frameinventory.frame.FrameRequestFields.Format;
import com.global.ct.frameinventory.frame.FrameRequestFields.Location;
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

    FrameService.WriteFrame toCommand() {
        return FrameRequestFields.toCommand(
                description, status, statusReason, location, format, commercial, externalReferences);
    }
}
