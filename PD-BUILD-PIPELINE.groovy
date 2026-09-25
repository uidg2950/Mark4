#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2017-2024 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  CONMOD-BUILD.groovy
*
*  Description: build Conmod
*
*******************************************************************************/
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def parsing_rule
def checkout_to
def properties_file = "${env.JOB_BASE_NAME}.properties"

//- Build node updated to Ubuntu 16
def build_node = 'dsu16'
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = 'ford_b3_test'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
def filter = ''
def stash_name = 'build-properties'
def warnings_only = 'false'

/*
 *  This list is to look for warning and error messages inside the /logs/target
 *  folder which starts with any of these words.
 */
def packages = [
    "audio-controller", "avutility-player", "caf", "conti", "curl", "fda", "imgmgr", "ipth-dme", "mms", "qcom-bsp", "sme",
    "dbus", "dbus-glib", "binutils", "glib", "protobuf", "expat", "eglibc", "conti-tvip"
]

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/

def default_releases = [ 'vcc-tcam-2.y', 'aivc-3.y', 'toyota-gdcm-2.y' ]
def stream_map = [
    (build_node):
    [
        'Build' : ['vcc-tcam-2.y', 'aivc-3.y', 'toyota-gdcm-2.y' ],
    ],
    (metrics_node):
    [
       'Metrics' : [],
       'NOT' : ['vcc-tcam-2.y', 'aivc-3.y', 'toyota-gdcm-2.y' ],
    ]
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
/* From build parameters */
    "BASE_VERSION=" + params.BASE_VERSION,
    "BUILD_CLOBBER=" + params.BUILD_CLOBBER,
    "BUILD_NOTES=" + params.BUILD_NOTES,
    "BUILD_RPM=" + params.BUILD_RPM,
    "CAS_TARGET_HW=" + params.CAS_TARGET_HW,
    "NEW_VERSION=" + params.NEW_VERSION,
    "OTP_BASELINE=" + params.OTP_BASELINE,        // renamed from PREVIOUS_BASELINE
    "PREVIOUS_VERSION=" + params.PREVIOUS_VERSION, // PREVIOUS_VERSION from Ford-na
    "PROJECT=" + params.PROJECT,
    "PUSH_RESULTS=" + params.PUSH_RESULTS,
    "RELEASE_ID=" + params.RELEASE_ID,
    "SEND_TO=" + params.SEND_TO,
    "UPDATE_BANNER=" + params.UPDATE_BANNER,
    "RELEASE_HOST=" + params.RELEASE_HOST,
    'FLAVOR=NOT_USED',
/* From gerrit trigger*/
/* From script */
    "FILTER=" + filter,
    "PACKAGES="+ packages.join(" "),
    "WARNINGS_ONLY=" + warnings_only,
]

/* prepare allowed stages */
build_stages = stream_map[build_node]
metrics_stages = stream_map[metrics_node]


/* Main Execution */
node(build_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    parsing_rule = "${checkout_to}/config/parsing/subaru"
    try
    {
        timestamps
        {
            node_stages = stream_map[build_node]
            checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

            /***********************************************/
            stage_name = 'Build'
            /***********************************************/
            if(check_stage(stage_name, build_stages[stage_name]))
            {
                stage("${stage_name}")
                {
                    env_list.add("WORKSPACE=" + workspace)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_PD_BUILD.sh")
                        save_environment(workspace, properties_file, stash_name)
                    } /* withEnv */
                }
            } /* check_stage */
        } /* timestap  */
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        save_environment(workspace, properties_file, stash_name)
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_NAME}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, parsingRulesPath: parsing_rule, unstableOnWarning: true, useProjectRule: false])
        } /* withEnv */
    } /* finally */
}  /* node */

node(metrics_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"
    node_stages = stream_map[metrics_node]

    checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
    /***********************************************/
    stage_name = 'Metrics'
    /***********************************************/
    if(check_stage(stage_name, metrics_stages[stage_name]))
    {
        stage("${stage_name}")
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            env_list.add('BUILD_STATUS=' + build_status)
           withEnv(env_list)
            {
                sh("""bash ${checkout_to}/linux/pipeline/HTP_BASE_METRICS.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PREVIOUS_BASELINE} ${env.CAS_TARGET_HW} ${env.BUILD_LOG_URL} ${env.WARNINGS_ONLY} '${env.PACKAGES}' ${env.FILTER}""")
                save_environment(workspace, properties_file, stash_name)
            } /* withEnv */
        } /* stage */
    } /* check_stage */
    /***********************************************/
    stage_name = 'NOT'
    /***********************************************/
    if (node_stages['NOT'].contains(RELEASE_ID))
    {
        stage 'NOT'
        env_list = update_environment(stash_name, properties_file, env_list)
        env_list.add('BUILD_STATUS=' + build_status)
        withEnv(env_list)
        {
            if ("${build_status}"== "success" )
            {
                sh("python3 ${checkout_to}/build_pd_email_generator.py ${env.BASELINE_NAME} ${env.OTP_BASELINE} ${env.EXTERNAL_BRANCH} ${env.CAS_TARGET_HW} ${env.FLAVOR} ${env.SEND_TO}")
            } /* if build_status contains */
        } /* withEnv */
    } /* if contains */
} /* node */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=')[0]
    def element_value = element.tokenize('=')[1]

    for (env in env_list)
    {
        def env_key = env.tokenize('=')[0]
        def env_value = env.tokenize('=')[1]

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name)
{
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    stash includes: '*.properties', name: stash_name
} /* save_environment */

def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /*
        Merges the env_list with the contents of the unstashed properties file
    */

    // is there a way to get the unstashed files in a String/List?
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []
    for (element in env_list)
    {
        def element_key = element.tokenize('=')[0]
        def element_value = element.tokenize('=')[1]

        for (property in properties)
        {
            def property_key = property.tokenize('=')[0]
            def property_value = property.tokenize('=')[1]

            // Check for null
            property_value = property_value ? property_value : ' '

            if (element_key == property_key && element_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${element_value}' --> '${property_value}'"
                element_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${element_key}=${element_value}")
    } /* for env_list */

    for (property in properties)
    {
        def updated = false
        def property_key = property.tokenize('=')[0]
        def property_value = property.tokenize('=')[1]

        // Check for null
        property_value = property_value ? property_value : ' '

        for (element in env_list)
        {
            def element_key = element.tokenize('=')[0]
            def element_value = element.tokenize('=')[1]

            // mark tag as alredy present
            updated = (element_key == property_key)

        } /* for env_list */

        if (!updated)
        {
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

@NonCPS
def check_stage(String stage_name, ArrayList node_stages)
{
    echo("Checking if ${stage_name} - ${params.RELEASE_ID} is allowed in ${node_stages}")
    return node_stages.contains(params.RELEASE_ID)
} /* check_stage */
