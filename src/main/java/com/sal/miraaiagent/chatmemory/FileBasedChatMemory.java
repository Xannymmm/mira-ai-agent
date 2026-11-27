package com.sal.miraaiagent.chatmemory;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;
import org.objenesis.strategy.StdInstantiatorStrategy;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class FileBasedChatMemory implements ChatMemory {

    private final String BASE_DIR;
    private final int maxMessages;
    private static final Pattern SAFE_CONVERSATION_ID = Pattern.compile("[a-zA-Z0-9_-]{1,128}");

    private static final Kryo kryo = new Kryo();

    static {
        kryo.setRegistrationRequired(false);
        // 设置实例化策略
        kryo.setInstantiatorStrategy(new StdInstantiatorStrategy());
    }

    // 构造对象时，指定文件保存目录
    public FileBasedChatMemory(String dir){
        this(dir, 20);
    }

    public FileBasedChatMemory(String dir, int maxMessages){
        this.BASE_DIR = dir;
        this.maxMessages = Math.max(1, maxMessages);
        File baseDir = new File(dir);
        if(!baseDir.exists() && !baseDir.mkdirs()){
            throw new IllegalStateException("Unable to create chat memory directory: " + dir);
        }
    }

    @Override
    public synchronized void add(String conversationId, Message message) {
        List<Message> messageList = getOrCreateConversation(conversationId);
        messageList.add(message);
        trimToWindow(messageList);
        saveConversation(conversationId, messageList);
    }

    @Override
    public synchronized void add(String conversationId, List<Message> messages) {
        List<Message> messageList = getOrCreateConversation(conversationId);
        messageList.addAll(messages);
        trimToWindow(messageList);
        saveConversation(conversationId, messageList);
    }

    @Override
    public List<Message> get(String conversationId) {
        return get(conversationId, maxMessages);
    }

    public List<Message> get(String conversationId, int lastN) {
        if (lastN <= 0) return List.of();
        List<Message> messageList = getOrCreateConversation(conversationId);
        int start = Math.max(0, messageList.size() - Math.min(lastN, maxMessages));
        return List.copyOf(messageList.subList(start, messageList.size()));
    }

    @Override
    public void clear(String conversationId) {
        File file = getConversationFile(conversationId);
        if (file.exists() && !file.delete()) {
            throw new IllegalStateException("Unable to clear chat memory for conversation");
        }
    }

    //获取或创建会话消息的列表
    private List<Message> getOrCreateConversation(String conversationId) {
        File file = getConversationFile(conversationId);
        List<Message> messages = new ArrayList<>();
        if (file.exists()) {
            try (Input input = new Input(new FileInputStream(file))) {
                synchronized (kryo) {
                    messages = kryo.readObject(input, ArrayList.class);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Unable to read chat memory", e);
            }
        }
        return messages;
    }

    //保存会话消息
    private void saveConversation(String conversationId, List<Message> messages) {
        File file = getConversationFile(conversationId);
        try (Output output = new Output(new FileOutputStream(file))) {
            synchronized (kryo) {
                kryo.writeObject(output, messages);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to save chat memory", e);
        }
    }

    //每个会话文件单独保存
    private File getConversationFile(String conversationId){
        if (conversationId == null || !SAFE_CONVERSATION_ID.matcher(conversationId).matches()) {
            throw new IllegalArgumentException("Invalid conversation ID");
        }
        return new File(BASE_DIR, conversationId + ".kyro");
    }

    private void trimToWindow(List<Message> messages) {
        if (messages.size() > maxMessages) {
            messages.subList(0, messages.size() - maxMessages).clear();
        }
    }

}
