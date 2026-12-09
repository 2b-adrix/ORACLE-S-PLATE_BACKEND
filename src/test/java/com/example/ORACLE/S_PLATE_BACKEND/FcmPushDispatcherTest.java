package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceToken;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.FcmDeviceTokenRepository;
import com.example.ORACLE.S_PLATE_BACKEND.notifications.service.FcmPushDispatcher;
import com.google.firebase.ErrorCode;
import com.google.firebase.FirebaseException;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FcmPushDispatcherTest {

    @Test
    void unconfiguredDispatcherIsSafeNoOp() {
        FcmDeviceTokenRepository repo = mock(FcmDeviceTokenRepository.class);
        FcmPushDispatcher dispatcher = new FcmPushDispatcher(repo);

        assertFalse(dispatcher.isConfigured());
        assertDoesNotThrow(() -> dispatcher.sendToUsersIfConfigured(
                List.of("user-1"),
                "Order Ready",
                "Pickup is ready",
                Map.of("orderId", "ord-1")
        ));
        verifyNoInteractions(repo);
    }

    @Test
    void configuredDispatcherSendsMessageAndRetriesTransientErrors() throws Exception {
        FcmDeviceTokenRepository repo = mock(FcmDeviceTokenRepository.class);
        FcmDeviceToken token = new FcmDeviceToken();
        token.setUserId("user-1");
        token.setAppFlavor("BUYER");
        token.setToken("valid-fcm-token-1234567890");
        when(repo.findByUserId("user-1")).thenReturn(List.of(token));

        AtomicInteger attempts = new AtomicInteger(0);
        FcmPushDispatcher dispatcher = new FcmPushDispatcher(repo, (Message message) -> {
            if (attempts.incrementAndGet() == 1) {
                throw mockMessagingException(MessagingErrorCode.UNAVAILABLE, "Temporary unavailability");
            }
            return "projects/the-oracle-s-plate/messages/msg-1";
        });

        assertTrue(dispatcher.isConfigured());
        dispatcher.sendToUsersIfConfigured(
                List.of("user-1"),
                "Order Confirmed",
                "Your meal is being prepared",
                Map.of("orderId", "ord-42", "eventType", "ORDER_PREPARING")
        );

        assertEquals(2, attempts.get());
        verify(repo, never()).delete(any());
    }

    @Test
    void unregisteredTokenIsAutomaticallyDeletedFromRepository() {
        FcmDeviceTokenRepository repo = mock(FcmDeviceTokenRepository.class);
        FcmDeviceToken staleToken = new FcmDeviceToken();
        staleToken.setUserId("user-2");
        staleToken.setAppFlavor("DELIVERY");
        staleToken.setToken("stale-fcm-token-abcdef1234");
        when(repo.findByUserId("user-2")).thenReturn(List.of(staleToken));

        FcmPushDispatcher dispatcher = new FcmPushDispatcher(repo, (Message message) -> {
            throw mockMessagingException(MessagingErrorCode.UNREGISTERED, "Requested entity was not found");
        });

        dispatcher.sendToUsersIfConfigured(
                List.of("user-2"),
                "New Delivery Offer",
                "Order ready for pickup",
                Map.of("orderId", "ord-99", "eventType", "DELIVERY_OFFER")
        );

        verify(repo, times(1)).delete(staleToken);
    }

    private static FirebaseMessagingException mockMessagingException(MessagingErrorCode code, String msg) {
        FirebaseMessagingException ex = Mockito.mock(FirebaseMessagingException.class);
        when(ex.getMessagingErrorCode()).thenReturn(code);
        when(ex.getMessage()).thenReturn(msg);
        return ex;
    }
}
