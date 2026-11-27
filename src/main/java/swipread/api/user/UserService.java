package swipread.api.user;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import swipread.api.common.ApiException;
import swipread.api.event.EventErasure;
import swipread.api.feed.FeedStore;
import swipread.api.mail.MailMessage;
import swipread.api.mail.MailOutbox;
import swipread.api.topic.TopicService;
import swipread.api.user.dto.MeResponse;
import swipread.api.user.dto.UpdateMeRequest;

import java.util.function.Function;

@Service
public class UserService {

    private final UserRepository users;
    private final TopicService topicService;
    private final EventErasure eventErasure;
    private final FeedStore feedStore;
    private final TransactionTemplate transaction;
    private final MailOutbox mailOutbox;

    public UserService(UserRepository users, TopicService topicService, EventErasure eventErasure, FeedStore feedStore,
                       TransactionTemplate transaction, MailOutbox mailOutbox) {
        this.users = users;
        this.topicService = topicService;
        this.eventErasure = eventErasure;
        this.feedStore = feedStore;
        this.transaction = transaction;
        this.mailOutbox = mailOutbox;
    }

    @Transactional(readOnly = true)
    public User get(String userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.notFound("User not found"));
    }

    @Transactional(readOnly = true)
    public MeResponse me(String userId) {
        return toResponse(get(userId));
    }

    @Transactional
    public MeResponse update(String userId, UpdateMeRequest request) {
        User user = get(userId);
        user.rename(request.displayName().strip());
        return toResponse(user);
    }

    /**
     * Supprime le compte et les données personnelles : thèmes et user_articles (cascade), événements, clés Redis.
     * La reco est prévenue par un message user_deleted pour effacer le profil et les lots du lecteur.
     */
    public void delete(String userId) {
        erase(userId, null);
    }

    /**
     * Suppression par un administrateur : le même effacement, puis un mail qui prévient la personne (mis en file
     * après l'oubli de ses mails en attente, dans la même transaction).
     */
    public void deleteByAdmin(String userId, Function<User, MailMessage> notice) {
        erase(userId, notice);
    }

    private void erase(String userId, Function<User, MailMessage> notice) {
        transaction.executeWithoutResult(status -> {
            User user = get(userId);
            eventErasure.eraseUser(userId);
            mailOutbox.forget(user.getEmail());
            users.delete(user);
            if (notice != null) {
                mailOutbox.enqueue(notice.apply(user));
            }
        });
        // Après le commit, pour ne rien effacer si la suppression échoue. Un remplissage déjà lancé peut recréer le
        // stock : il expire en 6 h et le token du compte supprimé est refusé.
        feedStore.clear(userId);
    }

    private MeResponse toResponse(User user) {
        return new MeResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getLocale(),
                user.getCreatedAt(), user.getRole(), user.isEmailVerified(), topicService.listForUser(user.getId()));
    }
}
