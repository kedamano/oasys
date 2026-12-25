package cn.gson.oasys.controller.ai;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Legacy page routes now redirect to the corresponding pages of the new
 * workspace SPA. The old FreeMarker pages have been removed.
 */
@Controller
public class LegacyRedirectController {

    @RequestMapping({ "/", "/index", "/home", "/main" })
    public String home(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute("userId") != null ? "redirect:/workspace" : "redirect:/app/login.html";
    }

    @RequestMapping({ "/task", "/taskmanage", "/mytask", "/mytasklist", "/seetask", "/addtask", "/edittask" })
    public String tasks() {
        return "redirect:/workspace/tasks";
    }

    @RequestMapping({ "/schedule", "/daymanage", "/daycalendar", "/editday" })
    public String schedule() {
        return "redirect:/workspace/schedule";
    }

    @RequestMapping({ "/attendce", "/attendceatt", "/attendcelist", "/attendceview", "/attendceedit", "/attendceedit2" })
    public String attendance() {
        return "redirect:/workspace/attendance";
    }

    @RequestMapping({ "/notice", "/infrommanage", "/informlist", "/informmanage", "/informshow", "/informedit" })
    public String notices() {
        return "redirect:/workspace/notices";
    }

    @RequestMapping({ "/mail", "/wmail", "/amail", "/smail", "/accountmanage", "/mailmanage", "/mailtitle" })
    public String mail() {
        return "redirect:/workspace/mail";
    }

    @RequestMapping({ "/filemanage", "/filetest", "/fileupload" })
    public String files() {
        return "redirect:/workspace/files";
    }

    @RequestMapping({ "/noteview", "/notewrite", "/noteedit", "/noteinfo", "/notetype", "/notecata" })
    public String notes() {
        return "redirect:/workspace/notes";
    }

    @RequestMapping({ "/chatmanage", "/chatlist", "/writechat", "/replymanage", "/adminmanage" })
    public String discuss() {
        return "redirect:/workspace/discuss";
    }

    @RequestMapping({ "/planview", "/myplan", "/planedit", "/realplantable", "/planviewtable" })
    public String plans() {
        return "redirect:/workspace/plans";
    }

    @RequestMapping({ "/flowmanage", "/procedure", "/auditing", "/flowdetail" })
    public String flows() {
        return "redirect:/workspace/flows";
    }

    @RequestMapping({ "/addrmanage", "/inaddrss", "/outaddrss", "/sharemess", "/mesharemess" })
    public String address() {
        return "redirect:/workspace/contacts";
    }

    @RequestMapping({ "/usermanage", "/useredit", "/deptmanage", "/positionmanage", "/rolemanage", "/testsysmenu",
            "/statusmanage", "/typemanage", "/userlogmanage", "/basicmanage", "/control" })
    public String admin() {
        return "redirect:/workspace/admin";
    }

    @RequestMapping({ "/userpanel", "/userpaneledit", "/editpaper", "/edituser" })
    public String profile() {
        return "redirect:/workspace/profile";
    }

    @RequestMapping({ "/ai", "/assistant" })
    public String assistant() {
        return "redirect:/workspace/assistant";
    }
}
