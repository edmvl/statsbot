package ru.zhendozzz.tgbot.messageStatBot.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import ru.zhendozzz.tgbot.messageStatBot.entity.Ads;
import ru.zhendozzz.tgbot.messageStatBot.entity.AdsFile;
import ru.zhendozzz.tgbot.messageStatBot.message_executor.MessageExecutor;
import ru.zhendozzz.tgbot.messageStatBot.repo.AdsFileRepository;
import ru.zhendozzz.tgbot.messageStatBot.repo.AdsRepository;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.AdStatus;
import ru.zhendozzz.tgbot.messageStatBot.util.enums.ChatSettingConstants;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdsServiceTest {

    @TempDir
    Path tempDir;

    private AdsRepository adsRepository;
    private AdsFileRepository adsFileRepository;
    private MessageExecutor messageExecutor;
    private SettingsService settingsService;
    private AdsService adsService;

    @BeforeEach
    void setUp() {
        adsRepository = mock(AdsRepository.class);
        adsFileRepository = mock(AdsFileRepository.class);
        messageExecutor = mock(MessageExecutor.class);
        settingsService = mock(SettingsService.class);
        when(settingsService.isEnabled(anyString(), any())).thenReturn(true);
        adsService = new AdsService(messageExecutor, adsRepository, adsFileRepository, settingsService);
        ReflectionTestUtils.setField(adsService, "uploadDir", tempDir.toString());
    }

    @Test
    void publishesTextPostWithoutFiles() {
        Ads ad = ad(1L, "-100", null);
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(1L)).thenReturn(List.of());
        when(messageExecutor.sendMessageWithoutPreview("-100", "Текст")).thenReturn(555);

        adsService.sendAds();

        verify(messageExecutor).sendMessageWithoutPreview("-100", "Текст");
        verify(adsRepository).save(ad);
        assertThat(ad.getLastMessage()).isEqualTo("555");
    }

    @Test
    void publishesPostWithFiles() throws IOException {
        Ads ad = ad(2L, "-200", null);
        AdsFile file = adsFile(2L, "photo.jpg");
        createStoredFile(2L, "photo.jpg");

        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(2L)).thenReturn(List.of(file));
        when(messageExecutor.sendMediaFiles(eq("-200"), eq("Текст"), anyList())).thenReturn("10,11");

        adsService.sendAds();

        verify(messageExecutor).sendMediaFiles(eq("-200"), eq("Текст"), anyList());
        verify(messageExecutor, never()).sendMessageWithoutPreview(any(), any());
        assertThat(ad.getLastMessage()).isEqualTo("10,11");
    }

    @Test
    void doesNotKeepBrokenLastMessageWhenSendFails() {
        Ads ad = ad(3L, "-300", null);
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(3L)).thenReturn(List.of());
        when(messageExecutor.sendMessageWithoutPreview("-300", "Текст")).thenReturn(null);

        adsService.sendAds();

        assertThat(ad.getLastMessage()).isNull();
        verify(adsRepository).save(ad);
    }

    @Test
    void removesAllMessagesOfFinishedPost() {
        Ads ad = ad(4L, "-400", "10,11");
        ad.setDateEnd(LocalDateTime.now().minusHours(1));
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));

        adsService.sendAds();

        verify(messageExecutor).deleteMessage(-400L, 10);
        verify(messageExecutor).deleteMessage(-400L, 11);
        verify(adsRepository).save(ad);
        assertThat(ad.getLastMessage()).isNull();
    }

    @Test
    void ignoresFinishedPostWithoutPublishedMessage() {
        Ads ad = ad(5L, "-500", null);
        ad.setDateEnd(LocalDateTime.now().minusHours(1));
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));

        adsService.sendAds();

        verify(messageExecutor, never()).deleteMessage(any(), any());
        verify(adsRepository, never()).save(any());
    }

    @Test
    void reconcilePublishesActivePostOnlyOnce() {
        Ads unpublished = ad(6L, "-600", null);
        Ads published = ad(7L, "-700", "42");
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(unpublished, published));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(6L)).thenReturn(List.of());
        when(messageExecutor.sendMessageWithoutPreview("-600", "Текст")).thenReturn(7);

        adsService.reconcileAds();

        verify(messageExecutor, times(1)).sendMessageWithoutPreview("-600", "Текст");
        verify(messageExecutor, never()).sendMessageWithoutPreview(eq("-700"), any());
    }

    @Test
    void updateRepublishesActivePost() {
        Ads existing = ad(10L, "-1000", null);
        when(adsRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(10L)).thenReturn(List.of());
        when(adsRepository.save(any(Ads.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(messageExecutor.sendMessageWithoutPreview("-1000", "Новое")).thenReturn(77);

        Ads source = new Ads();
        source.setChatId("-1000");
        source.setMessage("Новое");

        Ads saved = adsService.updateAd(10L, source);

        verify(messageExecutor).sendMessageWithoutPreview("-1000", "Новое");
        assertThat(saved.getLastMessage()).isEqualTo("77");
    }

    @Test
    void newAdminAdIsAlwaysActive() {
        when(adsRepository.save(any(Ads.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(adsFileRepository.findByAdsIdOrderByIdAsc(any())).thenReturn(List.of());
        Ads source = new Ads();
        source.setChatId("-100");
        source.setMessage("Новое");
        source.setStatus("PENDING");

        Ads saved = adsService.saveAd(source);

        assertThat(saved.getStatus()).isEqualTo(AdStatus.ACTIVE);
    }

    @Test
    void doesNotPublishInChatWithAdsDisabled() {
        Ads ad = ad(11L, "-1100", "5");
        when(adsRepository.findByStatus(AdStatus.ACTIVE)).thenReturn(List.of(ad));
        when(settingsService.isEnabled("-1100", ChatSettingConstants.ENABLE_ADS)).thenReturn(false);

        adsService.sendAds();

        verify(messageExecutor).deleteMessage(-1100L, 5);
        verify(messageExecutor, never()).sendMessageWithoutPreview(any(), any());
        assertThat(ad.getLastMessage()).isNull();
    }

    @Test
    void uploadFilesRejectsMoreThanMax() {
        Ads ad = ad(8L, "-800", null);
        when(adsRepository.findById(8L)).thenReturn(Optional.of(ad));
        when(adsFileRepository.countByAdsId(8L)).thenReturn(2L);

        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "a.txt", "text/plain", "a".getBytes()),
                new MockMultipartFile("files", "b.txt", "text/plain", "b".getBytes()));

        assertThatThrownBy(() -> adsService.uploadFiles(8L, files))
                .isInstanceOf(IllegalArgumentException.class);
        verify(adsFileRepository, never()).save(any());
    }

    @Test
    void uploadFilesStoresFilesOnDisk() throws IOException {
        Ads ad = ad(9L, "-900", null);
        when(adsRepository.findById(9L)).thenReturn(Optional.of(ad));
        when(adsFileRepository.countByAdsId(9L)).thenReturn(0L);

        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "a.txt", "text/plain", "a".getBytes()));

        adsService.uploadFiles(9L, files);

        verify(adsFileRepository).save(any(AdsFile.class));
        try (var walk = Files.walk(tempDir.resolve("ads").resolve("9"))) {
            assertThat(walk.filter(Files::isRegularFile).count()).isEqualTo(1);
        }
    }

    private Ads ad(Long id, String chatId, String lastMessage) {
        Ads ad = new Ads();
        ad.setId(id);
        ad.setChatId(chatId);
        ad.setMessage("Текст");
        ad.setLastMessage(lastMessage);
        ad.setStatus(AdStatus.ACTIVE);
        return ad;
    }

    private AdsFile adsFile(Long adsId, String storedName) {
        AdsFile file = new AdsFile();
        file.setId(100L);
        file.setAdsId(adsId);
        file.setOriginalName(storedName);
        file.setStoredName(storedName);
        return file;
    }

    private void createStoredFile(Long adsId, String name) throws IOException {
        Path dir = tempDir.resolve("ads").resolve(String.valueOf(adsId));
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(name), "content");
    }
}
