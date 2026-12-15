package com.example.scp.protocol;


public record ConsensusResult(boolean approved, String reason) {

    public static ConsensusResult pass() {
        return new ConsensusResult(true, "Passed anchor check");
    }

    public static ConsensusResult fail(String reason) {
        return new ConsensusResult(false, reason);
    }
}
