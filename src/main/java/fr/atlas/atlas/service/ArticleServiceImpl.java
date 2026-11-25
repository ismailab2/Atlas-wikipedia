package fr.atlas.atlas.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.exception.ArticleNotFoundException;

@Service
public class ArticleServiceImpl implements ArticleService {

    private final WikipediaClient wikipedia;

    public ArticleServiceImpl(WikipediaClient wikipedia){
        this.wikipedia = wikipedia;
    }

    @Override
    public LinksResponse getLinks(long pageId) {
        WikiPage source = wikipedia.findByPageId(pageId).orElseThrow(() -> new ArticleNotFoundException(pageId));
        List<LinkDto> links = wikipedia.fetchLinks(pageId).stream()
                .filter(p -> p.pageId() != pageId)
                .map(LinkDto::from)
                .sorted(Comparator.comparing(LinkDto::title))   // même tri que findLinkTargets
                .toList();
        ArticleRef article = new ArticleRef(source.pageId(), source.title());
        return new LinksResponse(article, links, links.size(), false, Instant.now());
    }

    @Override
    public SummaryResponse getSummary(long pageId) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'getSummary'");
    }

}