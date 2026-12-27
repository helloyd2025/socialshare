package com.social.bookshare.service;

import com.social.bookshare.service.impl.LoanHistoryServiceImpl.LoanAction;

public interface LoanHistoryService {
    void processAction(Long userBookId, Long actorId, Long targetBorrowerId, LoanAction action, String comment);
}
