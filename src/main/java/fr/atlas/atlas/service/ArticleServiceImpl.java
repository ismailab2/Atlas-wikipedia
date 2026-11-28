package fr.atlas.atlas.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import fr.atlas.atlas.client.WikiPage;
import fr.atlas.atlas.client.WikipediaClient;
import fr.atlas.atlas.dto.ArticleRef;
import fr.atlas.atlas.dto.LinkDto;
import fr.atlas.atlas.dto.LinksResponse;
import fr.atlas.atlas.dto.SummaryResponse;
import fr.atlas.atlas.persistence.entity.Article;
import fr.atlas.atlas.persistence.repository.ArticleBatchRepository.DiscoveredArticle;
import fr.atlas.atlas.persistence.repository.ArticleRepository;
import fr.atlas.atlas.persistence.repository.LinkRepository;

@Service
public class ArticleServiceImpl implements ArticleService {

    private final WikipediaClient wikipedia;
    private final ArticleVerificationService verificationService;
    private final ArticleSummaryService summaryService;
    private final ArticleRepository articleRepository;
    private final LinkRepository linkRepository;
    private final TransactionTemplate transactions;

    public ArticleServiceImpl(WikipediaClient wikipedia, ArticleVerificationService verificationService,
            ArticleSummaryService summaryService, ArticleRepository articleRepository,
            LinkRepository linkRepository, TransactionTemplate transactions){
        this.wikipedia = wikipedia;
        this.verificationService = verificationService;
        this.summaryService = summaryService;
        this.articleRepository = articleRepository;
        this.linkRepository = linkRepository;
        this.transactions = transactions;
    }

    // Pas de @Transactional ici : l'appel HTTP ne doit pas garder une connexion de base ouverte.
    @Override
    public LinksResponse getLinks(long pageId) {
        // Liens déjà en base : on les réutilise, sans appeler Wikipédia.
        Optional<Article> cached = articleRepository.findById(pageId).filter(Article::isExplored);
        if (cached.isPresent()) {
            Article source = cached.get();
            List<LinkDto> links = articleRepository.findLinkTargets(pageId).stream()
                    .map(LinkDto::from)
                    .toList();
            return new LinksResponse(new ArticleRef(source.getPageId(), source.getTitle()),
                    links, links.size(), true, source.getLinksFetchedAt());
        }

        // 404 si l'article n'existe pas, 422 si c'est une page d'homonymie ; suit les redirections.
        WikiPage source = verificationService.requireExplorable(pageId);
        List<WikiPage> fetched = wikipedia.fetchLinks(source.pageId()).stream()
                .filter(p -> p.pageId() != source.pageId())
                .toList();
        Instant now = Instant.now();

        transactions.executeWithoutResult(status -> saveLinks(source, fetched, now));

        List<LinkDto> links = fetched.stream()
                .map(LinkDto::from)
                .sorted(Comparator.comparing(LinkDto::title))   // même tri que findLinkTargets
                .toList();
        ArticleRef article = new ArticleRef(source.pageId(), source.title());
        return new LinksResponse(article, links, links.size(), false, now);
    }

    /** Une seule transaction : un échec ne laisse pas un article "exploré" sans ses liens. */
    private void saveLinks(WikiPage source, List<WikiPage> links, Instant now) {
        List<DiscoveredArticle> discovered = new ArrayList<>(links.size() + 1);
        discovered.add(new DiscoveredArticle(source.pageId(), source.title(), source.disambiguation()));
        links.forEach(l -> discovered.add(new DiscoveredArticle(l.pageId(), l.title(), l.disambiguation())));
        articleRepository.upsertAll(discovered);   // d'abord : link référence article

        linkRepository.deleteAllBySourcePageId(source.pageId());   // rafraîchissement (sans effet la 1re fois)
        linkRepository.insertIgnoringDuplicates(source.pageId(), links.stream().map(WikiPage::pageId).toList());

        Article article = articleRepository.findById(source.pageId()).orElseThrow();
        article.markLinksFetched(now);
        articleRepository.save(article);
    }

    @Override
    public SummaryResponse getSummary(long pageId) {
        return summaryService.getSummary(pageId);
    }

}