package com.sal.miraaiagent.rag;

import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

public class TripRagAdvisorCustomFactory {

    /**
     * 创建自定义的 RAG 检索增强顾问
     * @param vectorStore 向量存储
     * @param status 状态
     * @return 自定义的 RAG 检索增强顾问
     */

    public static Advisor doCreate(VectorStore vectorStore, String status){
        //过滤特定状态的文档
        Filter.Expression expression = new FilterExpressionBuilder()
                .eq("status", status)
                .build();

        VectorStoreDocumentRetriever documentRetriever = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .filterExpression(expression)//过滤条件
                .similarityThreshold(0.5)//相似度阈值
                .topK(3)//返回文档数量
                .build();

        return RetrievalAugmentationAdvisor.builder()
                .documentRetriever(documentRetriever)
                .queryAugmenter(TripContextualQueryAugmentorFactory.createInstance())
                .build();

    }
}
