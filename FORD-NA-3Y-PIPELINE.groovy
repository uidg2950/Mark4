#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2018-2024 Continental Automotive Systems, Inc., all rights reserved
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

// Gobals
// In order to save space we're deleting non-daily builds
def cleanup_whitelist = ['otp-1.y','otp-mdm9x28-2.y','otp-mdm9x50-2.y']

// Where to build
def build_node_map =
[
    'ford-na-3.y': 'daily_build && dsu16 && mdm9x15',
]




// Nodes
if(!build_node_map.containsKey(params.RELEASE_ID)){
    error "Build node not specified for ${params.RELEASE_ID}"
}
def build_node = build_node_map[params.RELEASE_ID]
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Metrics
def filter = ''
def stash_name = 'build-properties'
def warnings_only = 'false'

// Declare variables at global level
def checkout_to
def parsing_rule
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace

/*
 *  This list is to look for warning and error messages inside the /logs/target
 *  folder which starts with any of these words.
 */
def packages = [ "conti" ]

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/

def stream_map = [
    (build_node):
    [
        'Build' : ['ford-na-3.y'],
        'Klocwork'  : [],
        'Test' : [],
        'Staging'  : [],
    ],
    (metrics_node):
    [
       'Metrics' : [],
       'NOT' : ['ford-na-3.y'],
    ]
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
    "JENKINS_HOME=" + env.JENKINS_HOME,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
/* From build parameters */
    "EXTERNAL_PACKAGE=" + params.EXTERNAL_PACKAGE,
    "EXTERNAL_BRANCH=" + params.EXTERNAL_BRANCH,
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
            checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

            /***********************************************/
            stage_name = 'Build'
            /***********************************************/
            if(build_stages[stage_name].contains(params.RELEASE_ID))
            {
                stage("${stage_name}")
                {
                    env_list.add("WORKSPACE=" + workspace)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_FORD_B3_PD_BUILD.sh")
                        save_environment(workspace, properties_file, stash_name)
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Test'
            /***********************************************/
            if(build_stages[stage_name].contains(params.RELEASE_ID))
            {
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        /* Deploy images to make them avialable for testing team */
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh")

                        /* Temporal, all jobs should tests images*/
                        if("${env.RELEASE_ID}" == 'otp-1.y' || "${env.RELEASE_ID}" == 'otp-mdm9x28-2.y' )
                        {
                            /* Start test jobs */
                            sh("python3 ${checkout_to}/jenkins_trigger_test.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.JOB_BASE_NAME}")
                        }
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Klocwork'
            /***********************************************/
            if(build_stages[stage_name].contains(params.RELEASE_ID))
            {
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_KLOCWORK.sh ${env.BUILD_FILES_URL} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BASE_VERSION} ${env.CAS_TARGET_HW} ${env.NEW_VERSION} ${env.PREVIOUS_BASELINE} ${env.PUSH_RESULTS} ${env.BUILD_NUMBER} ${env.KLOCWORK_PROJECT} ${env.KLOCWORK_SERVER}")
                        sh("python3 ${checkout_to}/klocwork_report_issues.py ${env.KLOCWORK_SERVER} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.KLOCWORK_PROJECT} false ${env.PREVIOUS_BASELINE}")
                    } /* withEnv */
                }
            }

            /***********************************************/
            stage_name = 'Staging'
            /***********************************************/
            if(build_stages[stage_name].contains(params.RELEASE_ID))
            {
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh")
                    } /* withEnv */
                } /* stage */
            } /* check stage */
        } /* timestamp  */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        save_environment(workspace, properties_file, stash_name)
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_NAME}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: true, useProjectRule: true])
        } /* withEnv */
        if(!cleanup_whitelist.contains(params.RELEASE_ID)){
            /* Free space from the node */
            deleteDir()
        }
    } /* finally */
}  /* node */


node(metrics_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    def build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"

    checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
    /***********************************************/
    stage_name = 'Metrics'
    /***********************************************/
    if(metrics_stages[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            env_list.add('BUILD_STATUS=' + build_status)
            env_list.add('WORKSPACE=' + workspace)
            withEnv(env_list)
            {
                sh("""bash ${checkout_to}/linux/pipeline/HTP_BASE_METRICS.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PREVIOUS_BASELINE} ${env.CAS_TARGET_HW} ${env.BUILD_LOG_URL} ${env.WARNINGS_ONLY} '${env.PACKAGES}' ${env.FILTER}""")
                save_environment(workspace, properties_file, stash_name)
            } /* withEnv */
        } /* stage */
    } /* check stage */
    /***********************************************/
    stage_name = 'NOT'
    /***********************************************/
    if (metrics_stages[stage_name].contains(RELEASE_ID))
    {
        stage("${stage_name}")
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            env_list.add('BUILD_STATUS=' + build_status)
            withEnv(env_list)
            {
                if ("${build_status}"== "success" )
                {
                    sh("python3 ${checkout_to}/build_pd_email_generator.py ${env.BASELINE_NAME} ${env.OTP_BASELINE} ${env.EXTERNAL_BRANCH} ${env.CAS_TARGET_HW} ${env.FLAVOR} ${env.SEND_TO}")
                } /* if build_status contains */
            } /* withEnv */
        } /* stage */
    } /* check stage */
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
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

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
    if(isUnix()){
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */
