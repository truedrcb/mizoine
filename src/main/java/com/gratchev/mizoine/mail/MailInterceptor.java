package com.gratchev.mizoine.mail;

import java.security.Principal;
import java.util.List;

import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import com.gratchev.mizoine.repositories.FolderListing;
import com.gratchev.mizoine.repositories.RepositoryFiles;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * f15 step 112, f20 step 1: gives the inbox page the address of the mail page ({@code mail}), where the user may
 * import mail (D151), as the folder page gets its previews: the folder page knows nothing of mail.
 */
class MailInterceptor implements HandlerInterceptor {

	private final MailImport mailImport;

	MailInterceptor(final MailImport mailImport) {
		this.mailImport = mailImport;
	}

	@Override
	public void postHandle(final HttpServletRequest request, final HttpServletResponse response, final Object handler,
			final ModelAndView modelAndView) {
		final Principal principal = request.getUserPrincipal();
		if (modelAndView != null && principal != null && "folder".equals(modelAndView.getViewName())
				&& modelAndView.getModel().get("listing") instanceof final FolderListing listing
				&& mailImport.offeredIn(principal.getName(), listing.repository(), RepositoryFiles.segments(listing.path()))) {
			modelAndView.addObject("mail", RepositoryFiles.url(listing.repository(), List.of(".mail"), true));
		}
	}
}
