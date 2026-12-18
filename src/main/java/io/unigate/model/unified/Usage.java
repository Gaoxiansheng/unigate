package io.unigate.model.unified;

import lombok.Data;

/** Token 用量。 */
@Data
public class Usage {
    private int promptTokens;
    private int completionTokens;
    private int totalTokens;

    public static Usage of(int p, int c) {
        Usage u = new Usage();
        u.setPromptTokens(p);
        u.setCompletionTokens(c);
        u.setTotalTokens(p + c);
        return u;
    }
}
