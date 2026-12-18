package io.unigate.model.unified;

import lombok.Data;

/** 统一响应选项。 */
@Data
public class UnifiedChoice {
    private int index;
    private UnifiedMessage message;
    private String finishReason;
}
