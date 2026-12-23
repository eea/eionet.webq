<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="sec" uri="http://www.springframework.org/security/tags" %>

<script type="text/javascript" src="<c:url value="/js/jquery-1.10.2.min.js"/>"></script>
<script type="text/javascript" src="<c:url value="/js/jquery-ui-1.10.3.custom.min.js"/>"></script>
<link rel="stylesheet" type="text/css" href="<c:url value="/css/jquery-ui-1.10.3.custom.min.css"/>">
<script type="text/javascript" src="<c:url value="/js/file-content.js"/>"></script>
<%-- CSRF token for postWithCsrfToken() below --%>
<sec:csrfMetaTags/>

<style type="text/css">
    .dialogTemplate {
        display: none;
    }
</style>

<script type="text/javascript">
    function popup(id, maxHeight, width) {
        $("#" + id).dialog({
            resizable: false,
            maxHeight: maxHeight,
            width: width,
            modal: true
        });
    }

    function removeDialog(dialogElement, callUrl) {
        dialogElement.dialog({
            resizable: false,
            maxHeight: 300,
            modal: true,
            buttons: {
                "Delete" : function() {
                    postWithCsrfToken(callUrl);
                },
                Cancel: function() {
                    $(this).dialog("close");
                }
            }
        });
    }

    // Delete actions change data, so they are sent as POST together with the CSRF token (a plain link is refused).
    function postWithCsrfToken(url) {
        var form = $('<form method="post"></form>').attr("action", url);
        $('<input type="hidden"/>')
                .attr("name", $("meta[name='_csrf_parameter']").attr("content"))
                .val($("meta[name='_csrf']").attr("content"))
                .appendTo(form);
        form.appendTo(document.body).submit();
    }
</script>