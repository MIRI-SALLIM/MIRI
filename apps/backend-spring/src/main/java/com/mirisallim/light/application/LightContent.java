package com.mirisallim.light.application;

import com.mirisallim.light.domain.LightQuestionLayout;
import com.mirisallim.light.domain.MgmtAxis;
import com.mirisallim.light.domain.ParticipantType;
import com.mirisallim.light.domain.TaglineTier;
import com.mirisallim.light.domain.TimeAxis;
import com.mirisallim.light.domain.TopicKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class LightContent {

  private static final String QUESTIONS = "light/questions-light-v1.json";
  private static final String COPY = "light/copy-light-v1.json";
  private static final String SPENDING_STYLE = "spending_style";
  private static final String SHARED_EXPENSE = "shared_expense";

  public record QuestionSet(
      String version, String title, String description, List<Question> questions) {}

  public record Question(
      String id,
      int order,
      String category,
      String target,
      String text,
      String subText,
      String type,
      List<Option> options) {}

  public record Option(String label, String value, String description) {}

  public record TypeCopy(
      String typeCode,
      String typeName,
      String typeDescription,
      String recommendation,
      String time,
      String timeLabel,
      String timeDescription,
      String mgmt,
      String mgmtLabel,
      String mgmtDescription) {}

  record AxisCopy(String label, String description) {}

  record TypeText(String typeName, String typeDescription, String recommendation) {}

  record CopyFile(
      Map<String, AxisCopy> time,
      Map<String, AxisCopy> mgmt,
      Map<String, TypeText> types,
      Map<TaglineTier, String> taglines,
      Map<TopicKey, String> topics) {}

  private final QuestionSet questionSet;
  private final Map<String, Question> questionsById = new HashMap<>();
  private final LightQuestionLayout layout;
  private final Map<ParticipantType, TypeCopy> typeCopies = new HashMap<>();
  private final Map<TaglineTier, String> taglines;
  private final Map<TopicKey, String> topics;

  public LightContent(JsonMapper jsonMapper) {
    this.questionSet = read(jsonMapper, QUESTIONS, QuestionSet.class);
    questionSet.questions().forEach(question -> questionsById.put(question.id(), question));
    this.layout = layoutOf(questionSet.questions());

    CopyFile copy = read(jsonMapper, COPY, CopyFile.class);
    for (TimeAxis time : TimeAxis.values()) {
      for (MgmtAxis mgmt : MgmtAxis.values()) {
        ParticipantType type = new ParticipantType(time, mgmt);
        typeCopies.put(type, typeCopy(copy, type));
      }
    }
    this.taglines = complete(copy.taglines(), TaglineTier.class);
    this.topics = complete(copy.topics(), TopicKey.class);
  }

  public String currentVersion() {
    return questionSet.version();
  }

  public Optional<QuestionSet> questions(String version) {
    return questionSet.version().equals(version) ? Optional.of(questionSet) : Optional.empty();
  }

  public LightQuestionLayout layout() {
    return layout;
  }

  public TypeCopy typeCopy(ParticipantType type) {
    return typeCopies.get(type);
  }

  public String tagline(TaglineTier tier) {
    return taglines.get(tier);
  }

  public String topic(TopicKey topic) {
    return topics.get(topic);
  }

  public String questionText(String questionId) {
    return question(questionId).text();
  }

  public String optionLabel(String questionId, int index) {
    return question(questionId).options().get(index).label();
  }

  private Question question(String questionId) {
    Question question = questionsById.get(questionId);
    if (question == null) {
      throw new IllegalArgumentException("unknown Light question " + questionId);
    }
    return question;
  }

  private static LightQuestionLayout layoutOf(List<Question> questions) {
    int optionCount = questions.getFirst().options().size();
    if (questions.stream().anyMatch(question -> question.options().size() != optionCount)) {
      throw new IllegalStateException(QUESTIONS + " must give every question the same options");
    }
    Function<String, Integer> indexOf =
        id ->
            IntStream.range(0, questions.size())
                .filter(i -> questions.get(i).id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(QUESTIONS + " has no " + id));
    return new LightQuestionLayout(
        questions.size(),
        optionCount,
        SPENDING_STYLE,
        indexOf.apply(SPENDING_STYLE),
        SHARED_EXPENSE,
        indexOf.apply(SHARED_EXPENSE));
  }

  private static TypeCopy typeCopy(CopyFile copy, ParticipantType type) {
    String time = type.time().name().toLowerCase(Locale.ROOT);
    String mgmt = type.mgmt().name().toLowerCase(Locale.ROOT);
    AxisCopy timeCopy = required(copy.time(), time);
    AxisCopy mgmtCopy = required(copy.mgmt(), mgmt);
    TypeText text = required(copy.types(), type.code());
    return new TypeCopy(
        type.code(),
        text.typeName(),
        text.typeDescription(),
        text.recommendation(),
        time,
        timeCopy.label(),
        timeCopy.description(),
        mgmt,
        mgmtCopy.label(),
        mgmtCopy.description());
  }

  private static <K extends Enum<K>> Map<K, String> complete(Map<K, String> copy, Class<K> keys) {
    Map<K, String> complete = new EnumMap<>(keys);
    for (K key : keys.getEnumConstants()) {
      complete.put(key, required(copy, key));
    }
    return complete;
  }

  private static <K, V> V required(Map<K, V> copy, K key) {
    V value = copy.get(key);
    if (value == null) {
      throw new IllegalStateException(COPY + " has no copy for " + key);
    }
    return value;
  }

  private static <T> T read(JsonMapper jsonMapper, String path, Class<T> type) {
    try (InputStream in = new ClassPathResource(path).getInputStream()) {
      return jsonMapper.readValue(in, type);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
