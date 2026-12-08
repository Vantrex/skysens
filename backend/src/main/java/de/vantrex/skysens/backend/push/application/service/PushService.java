package de.vantrex.skysens.backend.push.application.service;

import de.vantrex.skysens.backend.push.application.port.in.BroadcastUseCase;
import de.vantrex.skysens.backend.push.application.port.out.PushChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Hands messages to the channel; a failure is logged, never thrown at the feature that pushes. */
@Service
public class PushService implements BroadcastUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(PushService.class);

    private final PushChannel channel;

    public PushService(PushChannel channel) {
        this.channel = channel;
    }

    @Override
    public void broadcast(Object message) {
        try {
            channel.sendToAll(message);
        } catch (RuntimeException e) {
            LOG.warn("Push: broadcast failed ({})", e.getClass().getSimpleName());
        }
    }

    @Override
    public int connections() {
        return channel.connections();
    }
}
