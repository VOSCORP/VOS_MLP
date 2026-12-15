package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.signatures.SignAction;
import com.voscorp.vosmlp.signatures.SignatureHandler;
import com.voscorp.vosmlp.signatures.SignatureRequest;
import org.springframework.stereotype.Component;

// После подписи куратора применяем решение: меняем роль старосты
@Component
public class VotingDecisionSignHandler implements SignatureHandler {
    private final VotingDecisionService decisions;

    public VotingDecisionSignHandler(VotingDecisionService decisions) {
        this.decisions = decisions;
    }

    @Override
    public SignAction action() { return SignAction.VOTING_DECISION; }

    @Override
    public void onConfirmed(SignatureRequest request, AppUser signer) {
        decisions.apply(request.getTargetId(), signer);
    }
}