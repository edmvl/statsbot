package ru.zhendozzz.tgbot.messageStatBot.rest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import ru.zhendozzz.tgbot.messageStatBot.service.BlockedUserService;
import ru.zhendozzz.tgbot.messageStatBot.service.CurrentUserService;
import ru.zhendozzz.tgbot.messageStatBot.util.AccessConstants;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Глобальные блокировки Mini App — только супер-админ. */
@Controller
@RequestMapping("/app/blocked-users")
public class BlockedUsersController {

    private final BlockedUserService blockedUserService;
    private final CurrentUserService currentUserService;

    public BlockedUsersController(BlockedUserService blockedUserService,
                                  CurrentUserService currentUserService) {
        this.blockedUserService = blockedUserService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        if (!currentUserService.isSuperAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return null;
        }
        model.addAttribute("blockedUsers", blockedUserService.findAll());
        return "blocked-users";
    }

    @PostMapping("/block")
    public String block(@RequestParam("userId") String userId,
                        @RequestParam(value = "userName", required = false) String userName,
                        @RequestParam(value = "reason", required = false) String reason,
                        HttpServletRequest request,
                        HttpServletResponse response,
                        RedirectAttributes redirectAttributes) throws IOException {
        if (!currentUserService.isSuperAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return null;
        }
        String normalized = userId == null ? "" : userId.trim();
        if (!normalized.matches("\\d+")) {
            redirectAttributes.addFlashAttribute("blockError", "ID должен состоять только из цифр");
            return "redirect:/app/blocked-users";
        }
        if (String.valueOf(AccessConstants.SUPER_ADMIN_ID).equals(normalized)) {
            redirectAttributes.addFlashAttribute("blockError", "Нельзя заблокировать супер-админа");
            return "redirect:/app/blocked-users";
        }
        blockedUserService.block(normalized, userName, reason, currentUserService.idAsString(request));
        redirectAttributes.addFlashAttribute("blockSuccess", "Пользователь заблокирован");
        return "redirect:/app/blocked-users";
    }

    @PostMapping("/{userId}/unblock")
    public String unblock(@PathVariable("userId") String userId,
                          HttpServletRequest request,
                          HttpServletResponse response,
                          RedirectAttributes redirectAttributes) throws IOException {
        if (!currentUserService.isSuperAdmin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return null;
        }
        blockedUserService.unblock(userId);
        redirectAttributes.addFlashAttribute("blockSuccess", "Блокировка снята");
        return "redirect:/app/blocked-users";
    }
}
