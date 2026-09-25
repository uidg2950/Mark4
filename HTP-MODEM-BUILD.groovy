#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2016-2024 Continental Automotive Systems, Inc., all rights reserved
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

// Nodes
def build_node_map =
[
    'otp-1.13.y':           'daily_build && dsu12 && mdm9x15',
    'otp-1.30.2.y':         'daily_build && dsu16 && mdm9x15',
    'otp-1.y':              'daily_build && dsu16 && mdm9x15',
    'otp-host-1.y':         'daily_build && dsu16 && host',
    'otp-ipth-1.y':         'daily_build && dsu12 && mdm9x15',
    'otp-mdm9x28-2.y':      'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x50-2.y':      'daily_build && dsu16 && mdm9x50',
    'otp-sa415m-3.y':       'daily_build && dsu16 && sa415m',
    'otp-sa515m-3.y':       'daily_build && dsu16 && sa515m',
    'otp-sa515m-thick-3.y': 'daily_build && dsu16 && sa515m',
    'otp-pc-2.y':           'daily_build && dsu16 && pc',
]
def build_node
if(build_node_map.containsKey(params.RELEASE_ID)){
    build_node = build_node_map[params.RELEASE_ID]
} else {
    error "Build node not specified for ${params.RELEASE_ID}"
}

String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'


// Metrics
def build_user = 'uidg4627'
def filter = ''
def stash_name = 'build-properties'
def untracked_files = '0'
def warnings_only = 'false'

// Declare variables at global level
def checkout_to
def parsing_rule
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace

/*
 *  This list is to look for warning and error messages inside the /logs/target
 *  folder wich starts with any of these words.
 */
def packages = [ "conti" ]

/*
*    Now we set the KW projects in case they are needed
*/
String klocwork_project = ''
String klocwork_server = ''
if(klocwork.project_map.containsKey(params.RELEASE_ID))
{
    klocwork_project = klocwork.project_map["${params.RELEASE_ID}"]['project']
    klocwork_server = klocwork.project_map["${params.RELEASE_ID}"]['server']
}

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/
def default_releases = [
    'otp-1.13.y',
    'otp-1.30.2.y',
    'otp-1.y',
    'otp-host-1.y',
    'otp-ipth-1.y',
    'otp-mdm9x28-2.y',
    'otp-mdm9x50-2.y',
    'otp-sa415m-3.y',
    'otp-sa515m-3.y',
    'otp-sa515m-thick-3.y',
    'otp-oss-1.y',
    'otp-pc-2.y',
]
def stream_map = [
    (build_node):
    [
        'Build'             : default_releases,
        'Klocwork'          : default_releases,
        'Staging'           : [],
    ],
    (metrics_node):
    [
        'Metrics'           : default_releases,
        'Release Notes'     : [ 'otp-1.y',                                'otp-mdm9x28-2.y']
    ],
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JENKINS_HOME=' + env.JENKINS_HOME,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'BASE_VERSION=' + params.BASE_VERSION,
    'BUILD_CLOBBER=' + params.BUILD_CLOBBER,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'BUILD_RPM=' + params.BUILD_RPM,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'PREVIOUS_BASELINE=' + params.PREVIOUS_BASELINE,
    'PROJECT=' + params.PROJECT,
    'PUSH_RESULTS=' + params.PUSH_RESULTS,
    'RELEASE_ID=' + params.RELEASE_ID,
    'SEND_TO=' + params.SEND_TO,
    'UPDATE_BANNER=' + params.UPDATE_BANNER,
    'FLAVOR=NOT_USED',
/* From gerrit trigger*/
/* From script */
    'FILTER=' + filter,
    'KLOCWORK_PROJECT=' + klocwork_project,
    'KLOCWORK_SERVER=' + klocwork_server,
    'PACKAGES=' + packages.join(" "),
    'UNTRACKED_FILES=' + untracked_files,
    'WARNINGS_ONLY=' + warnings_only,
]

/* prepare allowed stages */
build_stages = stream_map[build_node]
metrics_stages = stream_map[metrics_node]

/* printenv */
echo "ENVIRONMENT"
echo "build_node=${build_node}"
echo env_list.toString()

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
                        sh("bash ${checkout_to}/linux/pipeline/HTP_MODEM_BUILD.sh")
                        save_environment(workspace, properties_file, stash_name)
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
                        sh("bash ${checkout_to}/linux/pipeline/HTP_MODEM_KLOCWORK.sh ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BASE_VERSION} ${env.BUILD_LOG_URL} ${env.BUILD_FILES_URL} ${env.KLOCWORK_SERVER} ${env.KLOCWORK_PROJECT}")
                        sh("python3 ${checkout_to}/klocwork_report_issues.py ${env.KLOCWORK_SERVER} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.KLOCWORK_PROJECT} false ${env.PREVIOUS_BASELINE}")
                    } /* withEnv */
                } /* check stage */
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
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME}")
                    } /* withEnv */
                } /* stage */
            } /* check stage */
        } /* timestamp */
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

        /* Free space from the node */
        echo "Deleting working directory ${workspace}"
        deleteDir()

    } /* finally */
}  /* node */

node(metrics_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"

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
                // Copy the log_content generated by the console parser
                node('tp_buic-jenkins-dpk-1'){
                    def baseline_doc_dir="/u01/app/jenkins/documents/${env.RELEASE_ID}/${env.BASELINE_NAME}"
                    def jenkins_log_path="/opt/jenkins/homes/buic-jenkins-dpk-1/jobs/Telematics/jobs/${env.JOB_BASE_NAME}/builds/${env.BUILD_NUMBER}"
                    try {
                        sh("rsync -av ${jenkins_log_path}/log_content.html ${build_user}@${metrics_node}:${baseline_doc_dir}")
                    }
                    catch(Exception err) {
                        echo err.toString()
                        echo "WARNING: retrieval of log_content failed, check the host authentication string"
                    }
                } /* node */

                sh("""bash ${checkout_to}/linux/pipeline/HTP_BASE_METRICS.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PREVIOUS_BASELINE} ${env.CAS_TARGET_HW} ${env.BUILD_LOG_URL} ${env.WARNINGS_ONLY} '${env.PACKAGES}' ${env.FILTER}""")
                sh("""python3 ${checkout_to}/build_email_generator.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.BUILD_FILES_URL} '${env.BUILD_NOTES}' '${env.SEND_TO}' ${env.BUILD_STATUS}""")
                save_environment(workspace, properties_file, stash_name)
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
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")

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
