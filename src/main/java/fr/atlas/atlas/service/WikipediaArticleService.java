package fr.atlas.atlas.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.LinkRepository;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository;
import fr.atlas.atlas.persistence.repository.LinkBatchRepository;
import org.springframework.stereotype.Service;

@Service
public class WikipediaArticleService implements ArticleService {

    private final WikipediaClient wikipediaClient;
    private final ObjectMapper objectMapper;
    private final ArticleRepository articleRepository;
    private final LinkRepository linkRepository;
    private final ArticleBatchRepository articleBatchRepository;
    private final LinkBatchRepository linkBatchRepository;

    public WikipediaArticleService(
            WikipediaClient wikipediaClient,
            ObjectMapper objectMapper,
            ArticleRepository articleRepository,
            LinkRepository linkRepository,
            ArticleBatchRepository articleBatchRepository,
            LinkBatchRepository linkBatchRepository
    ) {
        this.wikipediaClient = wikipediaClient;
        this.objectMapper = objectMapper;
        this.articleRepository = articleRepository;
        this.linkRepository = linkRepository;
        this.articleBatchRepository = articleBatchRepository;
        this.linkBatchRepository = linkBatchRepository;
    }

    @Override
    public LinksResponse getLinks(long pageId) {
        throw new UnsupportedOperationException("À implémenter");
    }

    @Override
    public SummaryResponse getSummary(long pageId) {
        throw new UnsupportedOperationException("À implémenter");
    }
}