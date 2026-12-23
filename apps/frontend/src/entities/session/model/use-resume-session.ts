import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";

import { rememberSession } from "../lib/remember-session";
import { resolveResumePath } from "../lib/resume-path";

/** 이 브라우저의 진행 중인 세션으로 돌아간다. */
export function useResumeSession() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: resolveResumePath,
    onSuccess: (path, sessionId) => {
      rememberSession(queryClient, sessionId);
      navigate(path);
    },
  });
}
