package au.org.ala.biocache.dao;

import au.org.ala.biocache.dto.SpatialSearchRequestDTO;
import au.org.ala.biocache.util.solr.FieldMappingUtil;
import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.params.SolrParams;
import org.apache.solr.common.util.NamedList;
import org.apache.solr.common.util.SimpleOrderedMap;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link SearchDAOImpl#countsAndUniqueValuesPerFacetValue}: one JSON facet query that
 * returns the record count and estimated number of species of every species list.
 */
public class SearchDAOImplCountsPerFacetValueTest {

    private SearchDAOImpl searchDAO;
    private IndexDAO indexDao;

    @Before
    public void setUp() throws Exception {
        searchDAO = spy(new SearchDAOImpl());
        doReturn(new SolrQuery("*:*")).when(searchDAO).initSolrQuery(any(), anyBoolean(), any());

        indexDao = mock(IndexDAO.class);
        searchDAO.indexDao = indexDao;

        searchDAO.fieldMappingUtil = mock(FieldMappingUtil.class);
        when(searchDAO.fieldMappingUtil.translateFieldName(anyString())).thenAnswer(i -> i.getArgument(0));
    }

    private static SimpleOrderedMap<Object> bucket(String value, long count, Long unique) {
        SimpleOrderedMap<Object> bucket = new SimpleOrderedMap<>();
        bucket.add("val", value);
        bucket.add("count", count);
        if (unique != null) {
            bucket.add("unique", unique);
        }
        return bucket;
    }

    private void respondWith(SimpleOrderedMap<Object> facets) throws Exception {
        // like a real Solr response, the top level is a SimpleOrderedMap
        NamedList<Object> response = new SimpleOrderedMap<>();
        if (facets != null) {
            response.add("facets", facets);
        }
        QueryResponse queryResponse = new QueryResponse();
        queryResponse.setResponse(response);
        when(indexDao.query(any(SolrParams.class))).thenReturn(queryResponse);
    }

    @Test
    public void countsAndSpeciesPerListInOneQuery() throws Exception {
        SimpleOrderedMap<Object> values = new SimpleOrderedMap<>();
        values.add("buckets", Arrays.asList(bucket("dr1", 120, 15L), bucket("dr2", 7, null)));
        SimpleOrderedMap<Object> facets = new SimpleOrderedMap<>();
        facets.add("count", 127);
        facets.add("values", values);
        respondWith(facets);

        Map<String, long[]> result = searchDAO.countsAndUniqueValuesPerFacetValue(
                new SpatialSearchRequestDTO(), "speciesListUid", "scientificName");

        assertEquals(2, result.size());
        assertArrayEquals(new long[]{120, 15}, result.get("dr1"));
        // a bucket without a unique estimate
        assertArrayEquals(new long[]{7, 0}, result.get("dr2"));

        ArgumentCaptor<SolrParams> query = ArgumentCaptor.forClass(SolrParams.class);
        verify(indexDao, times(1)).query(query.capture());
        assertEquals("0", query.getValue().get("rows"));
        assertEquals("{values:{type:terms,field:\"speciesListUid\",limit:-1,facet:{unique:\"hll(scientificName)\"}}}",
                query.getValue().get("json.facet"));
    }

    @Test
    public void noRecordsInArea() throws Exception {
        // Solr leaves out the facet when nothing matches
        SimpleOrderedMap<Object> facets = new SimpleOrderedMap<>();
        facets.add("count", 0);
        respondWith(facets);

        assertTrue(searchDAO.countsAndUniqueValuesPerFacetValue(
                new SpatialSearchRequestDTO(), "speciesListUid", "scientificName").isEmpty());
    }
}
