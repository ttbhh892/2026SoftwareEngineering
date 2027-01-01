package com.campus.animal.rescue.domain;
import java.time.Instant;
public record RescueClue(long id,long reporterId,long areaId,String summary,String privateData,String mediaIds,
        String status,Long verifierId,String reason,int version,Instant createdAt) {
    public enum Decision { VALID, REJECT, EXPIRE, DUPLICATE }
    public String verifiedStatus(Decision decision) {
        if(!status.equals("PENDING_VERIFICATION")) throw new IllegalStateException("线索已经核实");
        return switch(decision) { case VALID -> "VERIFIED"; case REJECT -> "REJECTED"; case EXPIRE -> "EXPIRED"; case DUPLICATE -> "DUPLICATE"; };
    }
}
