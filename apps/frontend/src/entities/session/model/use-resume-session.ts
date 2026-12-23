import { useMutation } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";

import { ACTIVE_SESSION_STORAGE_KEY } from "../api/active-session";
import { resolveResumePath } from "../lib/resume-path";

/** 이 브라우저의 진행 중인 세션으로 돌아간다. */
export function useResumeSession() {
  const navigate = useNavigate();

  return useMutation({
    mutationFn: resolveResumePath,
    onSuccess: (path, sessionId) => {
      sessionStorage.setItem(ACTIVE_SESSION_STORAGE_KEY, sessionId);
      navigate(path);
    },
  });
}
